package dev.sharedbody.body;

import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.core.SessionConfig;
import dev.sharedbody.core.SessionModel;
import dev.sharedbody.core.SessionRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Entry point for everything the commands, network handlers and events do to sessions. */
public final class SessionManager {
	private static final SessionRegistry REGISTRY = new SessionRegistry(RandomGenerator.getDefault());
	private static final Map<UUID, BodySession> RUNNING = new HashMap<>();

	private SessionManager() {
	}

	public static SessionRegistry registry() {
		return REGISTRY;
	}

	public static SessionModel modelOf(ServerPlayer p) {
		return REGISTRY.ofPlayer(p.getUUID());
	}

	public static BodySession runningOf(ServerPlayer p) {
		SessionModel m = modelOf(p);
		return m == null ? null : RUNNING.get(m.id());
	}

	/** The session whose body this is. */
	private static BodySession ofBody(BodyPlayer body) {
		for (BodySession s : RUNNING.values()) {
			if (s.body() == body) {
				return s;
			}
		}
		return null;
	}

	public static ServerPlayer inventoryOwnerOf(BodyPlayer body) {
		BodySession s = ofBody(body);
		return s == null ? null : s.inventoryOwner();
	}

	public static boolean mayUseInventory(ServerPlayer p) {
		BodySession s = runningOf(p);
		return s != null && s.mayUseInventory(p);
	}

	// ---- commands ----

	public static SessionModel create(ServerPlayer host, String name, SessionConfig config) {
		return REGISTRY.create(host.getUUID(), name, config);
	}

	public static String invite(ServerPlayer host, ServerPlayer target) {
		SessionModel s = modelOf(host);
		if (s == null) {
			return "You are not in a session";
		}
		if (!s.host().equals(host.getUUID())) {
			return "Only the host can invite players";
		}
		if (target.getUUID().equals(host.getUUID())) {
			return "You cannot invite yourself";
		}
		if (modelOf(target) != null) {
			return target.getGameProfile().name() + " is already in a session";
		}
		if (s.size() >= 7) {
			return "The session is full";
		}
		return s.invite(target.getUUID()) ? null : target.getGameProfile().name() + " is already invited";
	}

	public static String join(MinecraftServer server, ServerPlayer p, String sessionName) {
		SessionModel s = REGISTRY.byName(sessionName);
		if (s == null) {
			return "No session called " + sessionName;
		}
		String err = REGISTRY.join(p.getUUID(), s);
		if (err != null) {
			return err;
		}
		BodySession running = RUNNING.get(s.id());
		if (running != null) {
			running.addViewer(p);
		}
		return null;
	}

	public static String start(MinecraftServer server, ServerPlayer requester, boolean privileged) {
		SessionModel s = modelOf(requester);
		if (s == null) {
			return "You are not in a session";
		}
		if (!privileged && !s.host().equals(requester.getUUID())) {
			return "Only the host can start the session";
		}
		String err = s.start();
		if (err != null) {
			return err;
		}
		RUNNING.put(s.id(), BodySession.start(server, s));
		SharedBodyMod.LOGGER.info("Started shared body session {} with {} players", s.name(), s.size());
		return null;
	}

	public static String stop(MinecraftServer server, ServerPlayer requester, boolean privileged) {
		SessionModel s = modelOf(requester);
		if (s == null) {
			return "You are not in a session";
		}
		if (!privileged && !s.host().equals(requester.getUUID())) {
			return "Only the host can stop the session";
		}
		stopSession(server, s);
		return null;
	}

	public static void stopSession(MinecraftServer server, SessionModel s) {
		BodySession running = RUNNING.remove(s.id());
		if (running != null) {
			running.shutdown(true);
		}
		REGISTRY.stop(s);
	}

	public static String shuffle(ServerPlayer requester, boolean privileged) {
		SessionModel s = modelOf(requester);
		if (s == null) {
			return "You are not in a session";
		}
		if (!privileged && !s.host().equals(requester.getUUID())) {
			return "Only the host can shuffle";
		}
		if (!s.shuffle()) {
			return "The session has not started yet";
		}
		BodySession running = RUNNING.get(s.id());
		if (running != null) {
			running.afterOwnershipChange(true);
		}
		return null;
	}

	/** Minutes of 0 turn the automatic shuffle off. */
	public static String setTimer(ServerPlayer requester, int minutes, boolean privileged) {
		SessionModel s = modelOf(requester);
		if (s == null) {
			return "You are not in a session";
		}
		if (!privileged && !s.host().equals(requester.getUUID())) {
			return "Only the host can change the timer";
		}
		if (minutes < 0 || minutes > 24 * 60) {
			return "Minutes must be between 0 and 1440";
		}
		s.setShuffleMinutes(minutes);
		BodySession running = RUNNING.get(s.id());
		if (running != null) {
			running.syncAll();
		}
		return null;
	}

	public static void leave(MinecraftServer server, ServerPlayer p) {
		SessionModel s = modelOf(p);
		if (s != null) {
			removeFromSession(server, p, s, false);
		}
	}

	private static void removeFromSession(MinecraftServer server, ServerPlayer p, SessionModel s, boolean disconnect) {
		BodySession running = RUNNING.get(s.id());
		SessionModel.Change change = disconnect ? REGISTRY.disconnect(p.getUUID()) : REGISTRY.leave(p.getUUID());
		if (running == null) {
			return;
		}
		running.removeViewer(p);
		if (change == SessionModel.Change.ENDED) {
			RUNNING.remove(s.id());
			running.shutdown(true);
		} else if (change == SessionModel.Change.REASSIGNED) {
			running.afterOwnershipChange(true);
		}
	}

	// ---- events ----

	public static void onInput(ServerPlayer sender, CustomPacketPayload payload) {
		BodySession s = runningOf(sender);
		if (s != null) {
			s.handleInput(sender, payload);
		}
	}

	public static void onJoin(MinecraftServer server, ServerPlayer p) {
		for (BodySession s : RUNNING.values()) {
			s.sendSkin(p);
		}
		SessionModel s = REGISTRY.reconnect(p.getUUID());
		if (s == null && dev.sharedbody.compat.Compat.hasTag(p, ViewerLink.TAG) && ViewerLink.of(p) == null) {
			p.removeTag(ViewerLink.TAG);
			p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			p.setCamera(p);
			SharedBodyMod.LOGGER.info("Released {} from a shared body session that did not survive a restart", p.getGameProfile().name());
		}
		if (s != null) {
			BodySession running = RUNNING.get(s.id());
			if (running != null) {
				running.addViewer(p);
			}
		}
	}

	public static void onDisconnect(MinecraftServer server, ServerPlayer p) {
		SessionModel s = modelOf(p);
		if (s != null) {
			removeFromSession(server, p, s, true);
		}
	}

	public static void tick(MinecraftServer server) {
		for (SessionModel shuffled : REGISTRY.tick()) {
			BodySession running = RUNNING.get(shuffled.id());
			if (running != null) {
				running.afterOwnershipChange(true);
			}
		}
		for (BodySession s : new ArrayList<>(RUNNING.values())) {
			if (s.model().state() == SessionModel.State.ENDED) {
				RUNNING.remove(s.model().id());
				s.shutdown(true);
				continue;
			}
			s.tick();
		}
	}

	public static void shutdown(MinecraftServer server) {
		for (SessionModel s : REGISTRY.all()) {
			stopSession(server, s);
		}
	}

	public static List<BodySession> running() {
		return new ArrayList<>(RUNNING.values());
	}
}
