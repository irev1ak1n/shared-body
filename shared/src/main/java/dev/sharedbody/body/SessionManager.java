package dev.sharedbody.body;

import com.mojang.authlib.GameProfile;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.core.Assignment;
import dev.sharedbody.core.Category;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** Owns every live session on the server. */
public final class SessionManager {
	private static final List<BodySession> SESSIONS = new ArrayList<>();

	private SessionManager() {
	}

	public static BodySession of(ServerPlayer p) {
		for (BodySession s : SESSIONS) {
			if (s.has(p.getUUID())) {
				return s;
			}
		}
		return null;
	}

	/** Proof-of-concept start: first player drives movement, second drives the camera. */
	public static BodySession startPoc(MinecraftServer server, ServerPlayer mover, ServerPlayer looker) {
		GameProfile profile = new GameProfile(UUID.randomUUID(), "SharedBody");
		BodyPlayer body = new BodyPlayer(server, mover.level(), profile);
		body.connection = null;
		server.getPlayerList().placeNewPlayer(new FakeConnection(), body, CommonListenerCookie.createInitial(profile, false));
		dev.sharedbody.compat.Compat.snapTo(body, mover.getX(), mover.getY(), mover.getZ(), mover.getYRot(), 0f);
		body.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);

		BodySession session = new BodySession(body);
		session.addParticipant(mover);
		session.addParticipant(looker);

		Map<Category, UUID> owners = new EnumMap<>(Category.class);
		for (Category c : Category.values()) {
			owners.put(c, mover.getUUID());
		}
		owners.put(Category.LOOKING, looker.getUUID());
		session.setAssignment(new Assignment(owners));
		session.syncAll(server);
		SESSIONS.add(session);
		SharedBodyMod.LOGGER.info("Started shared body session for {} and {}", mover.getName().getString(), looker.getName().getString());
		return session;
	}

	public static void stop(MinecraftServer server, BodySession session) {
		SESSIONS.remove(session);
		for (UUID id : session.participantIds()) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				session.restore(p);
			}
		}
		server.getPlayerList().remove(session.body());
	}

	public static void onMove(ServerPlayer sender, Payloads.MoveInput in) {
		BodySession s = of(sender);
		if (s != null) {
			s.onMove(sender, in);
		}
	}

	public static void onLook(ServerPlayer sender, Payloads.LookInput in) {
		BodySession s = of(sender);
		if (s != null) {
			s.onLook(sender, in);
		}
	}

	public static void onDisconnect(ServerPlayer p) {
		BodySession s = of(p);
		if (s != null) {
			MinecraftServer server = p.level().getServer();
			stop(server, s);
		}
	}

	public static void tick(MinecraftServer server) {
		// Per-tick session work (shuffle timer, HUD sync) goes here as features land.
	}

	public static void shutdown(MinecraftServer server) {
		for (BodySession s : new ArrayList<>(SESSIONS)) {
			stop(server, s);
		}
	}
}
