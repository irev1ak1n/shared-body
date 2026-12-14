package dev.sharedbody.body;

import com.mojang.authlib.GameProfile;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.compat.Compat;
import dev.sharedbody.core.Assignment;
import dev.sharedbody.core.Category;
import dev.sharedbody.core.InputGate;
import dev.sharedbody.core.SessionConfig;
import dev.sharedbody.core.SessionModel;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** A running session in the world: the body, the linked participants and the input rules. */
public final class BodySession {
	private static final float TURN_SCALE = 0.15f;
	private static final int RESPAWN_DELAY_TICKS = 60;

	private final MinecraftServer server;
	private final SessionModel model;
	private final Map<UUID, ViewerLink> links = new LinkedHashMap<>();
	private final InputGate[] gates = new InputGate[Category.COUNT];
	private BodyPlayer body;
	private int deadTicks;
	private int lastHeldSlot = -1;
	private int tickCount;

	private BodySession(MinecraftServer server, SessionModel model) {
		this.server = server;
		this.model = model;
		for (int i = 0; i < gates.length; i++) {
			gates[i] = new InputGate();
		}
	}

	/** Spawns the body at the host and links every participant. The model must already be running. */
	static BodySession start(MinecraftServer server, SessionModel model) {
		BodySession s = new BodySession(server, model);
		ServerPlayer host = server.getPlayerList().getPlayer(model.host());
		s.body = s.spawnBody(host);
		for (UUID id : model.participants()) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				s.links.put(id, ViewerLink.attach(p, s.body));
			}
		}
		s.afterOwnershipChange(false);
		return s;
	}

	private BodyPlayer spawnBody(ServerPlayer host) {
		UUID bodyId = UUID.nameUUIDFromBytes(("sharedbody:" + model.id()).getBytes());
		GameProfile profile = Profiles.bodyProfile(bodyId);
		BodyPlayer b = new BodyPlayer(server, host.level(), profile);
		server.getPlayerList().placeNewPlayer(new FakeConnection(), b, CommonListenerCookie.createInitial(profile, false));
		Compat.snapTo(b, host.getX(), host.getY(), host.getZ(), host.getYRot(), 0f);
		b.setGameMode(GameType.SURVIVAL);
		return b;
	}

	public SessionModel model() { return model; }
	public BodyPlayer body() { return body; }
	public boolean has(UUID id) { return links.containsKey(id); }
	public List<UUID> viewerIds() { return new ArrayList<>(links.keySet()); }

	/** Who currently owns Crafting / Inventory, if they are online. */
	ServerPlayer inventoryOwner() {
		Assignment a = model.assignment();
		if (a == null) {
			return null;
		}
		ViewerLink link = links.get(a.ownerOf(Category.CRAFTING_INVENTORY));
		return link == null ? null : link.viewer;
	}

	boolean mayUseInventory(ServerPlayer p) {
		Assignment a = model.assignment();
		return a != null && a.owns(p.getUUID(), Category.CRAFTING_INVENTORY);
	}

	// ---- ownership ----

	/**
	 * Runs on the server thread, so no input is processed between releasing the old
	 * state and publishing the new one. Everything held is released first, which is what
	 * prevents stuck movement, mining, crouching or item use after a shuffle.
	 */
	void afterOwnershipChange(boolean notify) {
		body.clearInputs();
		for (InputGate g : gates) {
			g.reset();
		}
		for (ViewerLink link : links.values()) {
			link.viewer.closeContainer();
		}
		lastStatus = null;
		syncAll();
		updateSkin();
		if (notify) {
			for (ViewerLink link : links.values()) {
				announce(link.viewer);
			}
		}
	}

	private byte[] skinPng;
	private int skinRequest;

	/** Builds the combined skin in the background and sends it when ready. */
	void updateSkin() {
		Assignment assignment = model.assignment();
		if (assignment == null) {
			return;
		}
		List<SkinService.Input> inputs = new ArrayList<>();
		for (UUID id : model.participants()) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				inputs.add(new SkinService.Input(id, Profiles.skinUrl(p.getGameProfile()), Profiles.isSlim(p.getGameProfile())));
			}
		}
		int request = ++skinRequest;
		SkinService.compose(assignment, inputs).thenAccept(png -> server.execute(() -> {
			if (request == skinRequest) {
				skinPng = png;
				sendSkin(null);
			}
		}));
	}

	/** Sends the current skin to one player, or to everyone with the mod when null. */
	void sendSkin(ServerPlayer only) {
		if (skinPng == null || body == null) {
			return;
		}
		Payloads.SkinSync payload = new Payloads.SkinSync(body.getId(), skinPng);
		List<ServerPlayer> targets = only != null ? List.of(only) : server.getPlayerList().getPlayers();
		for (ServerPlayer p : targets) {
			if (p != body && ServerPlayNetworking.canSend(p, Payloads.SkinSync.TYPE)) {
				ServerPlayNetworking.send(p, payload);
			}
		}
	}

	private void announce(ServerPlayer p) {
		StringBuilder sb = new StringBuilder("Your controls: ");
		boolean first = true;
		for (Category c : model.assignment().categoriesOf(p.getUUID())) {
			sb.append(first ? "" : ", ").append(label(c));
			first = false;
		}
		Component text = Component.literal(sb.toString());
		Compat.overlayMessage(p, text);
		p.sendSystemMessage(text);
	}

	public static String label(Category c) {
		return switch (c) {
			case MOVEMENT -> "Movement";
			case JUMP_CROUCH -> "Jump / Crouch";
			case LOOKING -> "Looking";
			case CRAFTING_INVENTORY -> "Crafting / Inventory";
			case ATTACK_BREAK -> "Attack / Break";
			case HOTBAR -> "Hotbar";
			case PLACE_INTERACT -> "Place / Interact";
		};
	}

	void addViewer(ServerPlayer p) {
		if (!links.containsKey(p.getUUID())) {
			links.put(p.getUUID(), ViewerLink.attach(p, body));
		}
		afterOwnershipChange(true);
	}

	/** Releases a participant. Their own inventory comes back; the body keeps its items. */
	void removeViewer(ServerPlayer p) {
		ViewerLink link = links.remove(p.getUUID());
		if (link == null) {
			return;
		}
		link.detach();
		Compat.teleport(p, body.level(), body.getX(), body.getY(), body.getZ(), body.getYRot(), 0f);
		Payloads.SessionSync off = Payloads.SessionSync.inactive();
		if (ServerPlayNetworking.canSend(p, Payloads.SessionSync.TYPE)) {
			ServerPlayNetworking.send(p, off);
		}
	}

	// ---- input ----

	void handleInput(ServerPlayer sender, CustomPacketPayload payload) {
		if (!links.containsKey(sender.getUUID()) || model.assignment() == null) {
			return;
		}
		switch (payload) {
			case Payloads.MoveInput in -> {
				if (accepted(Category.MOVEMENT, sender, in.epoch(), in.seq())) {
					byte f = in.flags();
					body.setMovement((f & Payloads.MoveInput.FORWARD) != 0, (f & Payloads.MoveInput.BACK) != 0,
						(f & Payloads.MoveInput.LEFT) != 0, (f & Payloads.MoveInput.RIGHT) != 0, (f & Payloads.MoveInput.SPRINT) != 0);
				}
			}
			case Payloads.JumpCrouchInput in -> {
				if (accepted(Category.JUMP_CROUCH, sender, in.epoch(), in.seq())) {
					body.setJumpCrouch((in.flags() & Payloads.JumpCrouchInput.JUMP) != 0, (in.flags() & Payloads.JumpCrouchInput.SNEAK) != 0);
				}
			}
			case Payloads.LookInput in -> {
				if (accepted(Category.LOOKING, sender, in.epoch(), in.seq()) && Float.isFinite(in.yawDelta()) && Float.isFinite(in.pitchDelta())) {
					float yaw = Math.max(-360f, Math.min(360f, in.yawDelta()));
					float pitch = Math.max(-360f, Math.min(360f, in.pitchDelta()));
					body.setXRot(Math.max(-90f, Math.min(90f, body.getXRot() + pitch * TURN_SCALE)));
					body.setYRot(body.getYRot() + yaw * TURN_SCALE);
					body.setYHeadRot(body.getYRot());
					body.setYBodyRot(body.getYRot());
				}
			}
			case Payloads.AttackInput in -> {
				if (accepted(Category.ATTACK_BREAK, sender, in.epoch(), in.seq())) {
					body.setAttackHeld(in.held());
				}
			}
			case Payloads.UseInput in -> {
				if (accepted(Category.PLACE_INTERACT, sender, in.epoch(), in.seq())) {
					body.setUseHeld(in.held());
				}
			}
			case Payloads.HotbarInput in -> {
				if (accepted(Category.HOTBAR, sender, in.epoch(), in.seq())) {
					switch (in.action()) {
						case Payloads.HotbarInput.SELECT -> body.selectSlot(in.value());
						case Payloads.HotbarInput.SCROLL -> body.scrollSlot(in.value());
						case Payloads.HotbarInput.SWAP_HANDS -> body.swapHands();
						case Payloads.HotbarInput.DROP -> body.dropSelected(false);
						case Payloads.HotbarInput.DROP_ALL -> body.dropSelected(true);
						default -> { }
					}
				}
			}
			default -> { }
		}
	}

	private boolean accepted(Category c, ServerPlayer sender, int epoch, int seq) {
		return gates[c.ordinal()].check(model.assignment(), model.epoch(), sender.getUUID(), c, epoch, seq) == InputGate.Verdict.ACCEPT;
	}

	// ---- per tick ----

	void tick() {
		tickCount++;
		keepViewersAttached();
		handleDeath();
		int held = body.getInventory().getSelectedSlot();
		if (held != lastHeldSlot) {
			lastHeldSlot = held;
			links.values().forEach(ViewerLink::syncHeldSlot);
		}
		if (tickCount % 4 == 0) {
			sendStatus();
		}
		if (tickCount % 20 == 0 && model.timer().enabled()) {
			int seconds = (int) (model.timer().remainingTicks() / 20);
			for (ViewerLink link : links.values()) {
				if (ServerPlayNetworking.canSend(link.viewer, Payloads.TimerSync.TYPE)) {
					ServerPlayNetworking.send(link.viewer, new Payloads.TimerSync(model.epoch(), seconds));
				}
			}
		}
	}

	private Payloads.BodyStatus lastStatus;

	private void sendStatus() {
		List<ItemStack> hotbar = new ArrayList<>(9);
		for (int i = 0; i < 9; i++) {
			hotbar.add(body.getInventory().getItem(i).copy());
		}
		Payloads.BodyStatus status = new Payloads.BodyStatus(body.getHealth(), body.getAbsorptionAmount(), body.getFoodData().getFoodLevel(),
			body.experienceLevel, body.experienceProgress, body.getInventory().getSelectedSlot(), hotbar,
			body.getOffhandItem().copy());
		if (lastStatus != null && sameStatus(lastStatus, status)) {
			return;
		}
		lastStatus = status;
		for (ViewerLink link : links.values()) {
			if (ServerPlayNetworking.canSend(link.viewer, Payloads.BodyStatus.TYPE)) {
				ServerPlayNetworking.send(link.viewer, status);
			}
		}
	}

	private static boolean sameStatus(Payloads.BodyStatus a, Payloads.BodyStatus b) {
		if (a.health() != b.health() || a.absorption() != b.absorption() || a.food() != b.food() || a.xpLevel() != b.xpLevel()
			|| a.xpProgress() != b.xpProgress() || a.selected() != b.selected() || !ItemStack.matches(a.offhand(), b.offhand())) {
			return false;
		}
		for (int i = 0; i < 9; i++) {
			if (!ItemStack.matches(a.hotbar().get(i), b.hotbar().get(i))) {
				return false;
			}
		}
		return true;
	}

	/** Viewers follow the body through portals, and the camera is restored if vanilla dropped it. */
	private void keepViewersAttached() {
		if (!body.isAlive()) {
			return;
		}
		for (ViewerLink link : links.values()) {
			ServerPlayer v = link.viewer;
			if (v.level() != body.level()) {
				Compat.teleport(v, body.level(), body.getX(), body.getY(), body.getZ(), body.getYRot(), body.getXRot());
			}
			if (v.getCamera() != body) {
				v.setCamera(body);
			}
		}
	}

	private void handleDeath() {
		if (!body.isDeadOrDying()) {
			deadTicks = 0;
			return;
		}
		if (deadTicks++ == 0) {
			Component message = body.getCombatTracker().getDeathMessage();
			for (ViewerLink link : links.values()) {
				link.viewer.sendSystemMessage(message);
			}
		}
		if (deadTicks >= RESPAWN_DELAY_TICKS) {
			ServerPlayer fresh = server.getPlayerList().respawn(body, false, Entity.RemovalReason.KILLED);
			if (fresh instanceof BodyPlayer next) {
				body = next;
				for (ViewerLink link : links.values()) {
					link.bindInventory(body);
					link.viewer.setCamera(body);
				}
				afterOwnershipChange(false);
				deadTicks = 0;
				lastHeldSlot = -1;
			} else {
				SharedBodyMod.LOGGER.error("Body respawn produced a normal player; ending the session");
				model.end();
			}
		}
	}

	// ---- sync ----

	void syncAll() {
		for (ViewerLink link : links.values()) {
			sync(link.viewer);
		}
	}

	void sync(ServerPlayer p) {
		if (!ServerPlayNetworking.canSend(p, Payloads.SessionSync.TYPE)) {
			return;
		}
		List<UUID> ids = model.participants();
		List<Payloads.Member> members = new ArrayList<>();
		for (UUID id : ids) {
			ServerPlayer m = server.getPlayerList().getPlayer(id);
			String name = m == null ? "?" : m.getGameProfile().name();
			String skin = m == null ? "" : Profiles.skinUrl(m.getGameProfile());
			boolean slim = m != null && Profiles.isSlim(m.getGameProfile());
			members.add(new Payloads.Member(id, name, skin, slim));
		}
		List<Integer> owners = new ArrayList<>();
		for (Category c : Category.values()) {
			owners.add(ids.indexOf(model.assignment().ownerOf(c)));
		}
		int seconds = model.timer().enabled() ? (int) (model.timer().remainingTicks() / 20) : -1;
		ServerPlayNetworking.send(p, new Payloads.SessionSync(true, model.isRunning(), model.epoch(), body.getId(),
			model.name(), seconds, members, owners));
	}

	// ---- end of session ----

	/** Hands the body's items back according to policy and removes the body from the world. */
	void shutdown(boolean releaseViewers) {
		body.clearInputs();
		List<ServerPlayer> online = new ArrayList<>();
		for (UUID id : new ArrayList<>(links.keySet())) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) {
				online.add(p);
			}
		}
		for (ServerPlayer p : online) {
			if (releaseViewers) {
				removeViewer(p);
			}
		}
		links.clear();
		returnItems(online);
		server.getPlayerList().remove(body);
	}

	private void returnItems(List<ServerPlayer> receivers) {
		if (model.config().endInventoryPolicy == SessionConfig.EndInventoryPolicy.DROP || receivers.isEmpty()) {
			body.getInventory().dropAll();
			return;
		}
		var inventory = body.getInventory();
		int next = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			inventory.setItem(i, ItemStack.EMPTY);
			ServerPlayer target = receivers.get(next++ % receivers.size());
			target.getInventory().add(stack);
			if (!stack.isEmpty()) {
				Compat.dropItem(target, stack);
			}
		}
		int xp = body.totalExperience;
		if (xp > 0) {
			int share = xp / receivers.size();
			for (ServerPlayer p : receivers) {
				p.giveExperiencePoints(share);
			}
		}
	}
}
