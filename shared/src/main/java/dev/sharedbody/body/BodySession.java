package dev.sharedbody.body;

import dev.sharedbody.core.Assignment;
import dev.sharedbody.core.Category;
import dev.sharedbody.core.InputGate;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** One shared body and the players who drive it. Server thread only. */
public final class BodySession {
	private static final float TURN_SCALE = 0.15f;

	private final BodyPlayer body;
	private final Map<UUID, Saved> participants = new LinkedHashMap<>();
	private final InputGate moveGate = new InputGate();
	private final InputGate lookGate = new InputGate();
	private Assignment assignment;
	private int epoch;

	/** What we put back when a participant leaves or the session ends. */
	private record Saved(GameType gameType, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
	                     double x, double y, double z, float yaw, float pitch) {
	}

	BodySession(BodyPlayer body) {
		this.body = body;
	}

	public BodyPlayer body() {
		return body;
	}

	public Assignment assignment() {
		return assignment;
	}

	public int epoch() {
		return epoch;
	}

	public boolean has(UUID id) {
		return participants.containsKey(id);
	}

	public int size() {
		return participants.size();
	}

	public List<UUID> participantIds() {
		return new ArrayList<>(participants.keySet());
	}

	void addParticipant(ServerPlayer p) {
		participants.put(p.getUUID(), new Saved(p.gameMode(), p.level().dimension(),
			p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
		p.setGameMode(GameType.SPECTATOR);
		p.setCamera(body);
	}

	/** Atomic from the server's point of view: nothing ticks between these lines. */
	void setAssignment(Assignment next) {
		body.clearInputs();
		moveGate.reset();
		lookGate.reset();
		this.assignment = next;
		this.epoch++;
	}

	void syncAll(net.minecraft.server.MinecraftServer server) {
		for (UUID id : participants.keySet()) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				sync(p);
			}
		}
	}

	void sync(ServerPlayer p) {
		List<UUID> owners = new ArrayList<>();
		for (Category c : Category.values()) {
			owners.add(assignment.ownerOf(c));
		}
		ServerPlayNetworking.send(p, new Payloads.OwnershipSync(true, epoch, owners));
	}

	void onMove(ServerPlayer sender, Payloads.MoveInput in) {
		if (gateRejects(moveGate, sender, Category.MOVEMENT, in.epoch(), in.seq())) {
			return;
		}
		byte f = in.flags();
		body.forward = (f & Payloads.MoveInput.FORWARD) != 0;
		body.back = (f & Payloads.MoveInput.BACK) != 0;
		body.left = (f & Payloads.MoveInput.LEFT) != 0;
		body.right = (f & Payloads.MoveInput.RIGHT) != 0;
		body.sprint = (f & Payloads.MoveInput.SPRINT) != 0;
	}

	void onLook(ServerPlayer sender, Payloads.LookInput in) {
		if (gateRejects(lookGate, sender, Category.LOOKING, in.epoch(), in.seq())) {
			return;
		}
		if (!Float.isFinite(in.yawDelta()) || !Float.isFinite(in.pitchDelta())) {
			return;
		}
		float yawDelta = Math.max(-360f, Math.min(360f, in.yawDelta()));
		float pitchDelta = Math.max(-360f, Math.min(360f, in.pitchDelta()));
		float pitch = Math.max(-90f, Math.min(90f, body.getXRot() + pitchDelta * TURN_SCALE));
		body.setYRot(body.getYRot() + yawDelta * TURN_SCALE);
		body.setXRot(pitch);
		body.setYHeadRot(body.getYRot());
		body.setYBodyRot(body.getYRot());
	}

	private boolean gateRejects(InputGate gate, ServerPlayer sender, Category c, int packetEpoch, int seq) {
		if (!participants.containsKey(sender.getUUID())) {
			return true;
		}
		return gate.check(assignment, epoch, sender.getUUID(), c, packetEpoch, seq) != InputGate.Verdict.ACCEPT;
	}

	/** Puts a participant back where and how they were. */
	void restore(ServerPlayer p) {
		Saved s = participants.remove(p.getUUID());
		if (s == null) {
			return;
		}
		p.setCamera(p);
		p.setGameMode(s.gameType());
		ServerPlayNetworking.send(p, new Payloads.OwnershipSync(false, 0, List.of()));
		net.minecraft.server.level.ServerLevel level = p.level().getServer().getLevel(s.dimension());
		if (level != null) {
			dev.sharedbody.compat.Compat.teleport(p, level, s.x(), s.y(), s.z(), s.yaw(), s.pitch());
		}
	}
}
