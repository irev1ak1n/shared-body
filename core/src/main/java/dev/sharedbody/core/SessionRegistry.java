package dev.sharedbody.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** All sessions on one server, plus the short window in which a disconnected player may return. */
public final class SessionRegistry {
	private record Absent(SessionModel session, long expiresAtTick) {
	}

	private final RandomGenerator rng;
	private final Map<UUID, SessionModel> byId = new HashMap<>();
	private final Map<UUID, SessionModel> byPlayer = new HashMap<>();
	private final Map<UUID, Absent> absent = new HashMap<>();
	private long nowTick;

	public SessionRegistry(RandomGenerator rng) {
		this.rng = rng;
	}

	public List<SessionModel> all() {
		return new ArrayList<>(byId.values());
	}

	public SessionModel ofPlayer(UUID player) {
		return byPlayer.get(player);
	}

	public SessionModel byName(String name) {
		for (SessionModel s : byId.values()) {
			if (s.name().equalsIgnoreCase(name)) {
				return s;
			}
		}
		return null;
	}

	/** Creates a session hosted by the player. Returns an error text via the holder when it fails. */
	public SessionModel create(UUID host, String requestedName, SessionConfig config) {
		if (byPlayer.containsKey(host)) {
			throw new IllegalStateException("You are already in a session");
		}
		String base = requestedName == null || requestedName.isBlank() ? "session" : requestedName.toLowerCase(Locale.ROOT);
		String name = base;
		int n = 2;
		while (byName(name) != null) {
			name = base + "-" + n++;
		}
		SessionModel s = new SessionModel(name, host, config, rng);
		byId.put(s.id(), s);
		byPlayer.put(host, s);
		return s;
	}

	public String join(UUID player, SessionModel session) {
		if (byPlayer.containsKey(player)) {
			return "You are already in a session";
		}
		String err = session.join(player);
		if (err == null) {
			byPlayer.put(player, session);
			absent.remove(player);
		}
		return err;
	}

	/** Removes a player. Drops the session from the registry if it ended. */
	public SessionModel.Change leave(UUID player) {
		SessionModel s = byPlayer.remove(player);
		if (s == null) {
			return SessionModel.Change.NONE;
		}
		SessionModel.Change change = s.remove(player);
		if (change == SessionModel.Change.ENDED) {
			dissolve(s);
		}
		return change;
	}

	/** Disconnect: leaves the session but may come back within the grace period. */
	public SessionModel.Change disconnect(UUID player) {
		SessionModel s = byPlayer.get(player);
		if (s == null) {
			return SessionModel.Change.NONE;
		}
		boolean wasRunning = s.isRunning();
		SessionModel.Change change = leave(player);
		if (wasRunning && change != SessionModel.Change.ENDED && s.config().reconnectGraceSeconds > 0) {
			s.invite(player);
			absent.put(player, new Absent(s, nowTick + s.config().reconnectGraceSeconds * 20L));
		}
		return change;
	}

	/** Returns the session the returning player was put back into, or null. */
	public SessionModel reconnect(UUID player) {
		Absent a = absent.remove(player);
		if (a == null || a.expiresAtTick() < nowTick || a.session().state() != SessionModel.State.RUNNING) {
			return null;
		}
		return join(player, a.session()) == null ? a.session() : null;
	}

	public void stop(SessionModel s) {
		s.end();
		dissolve(s);
	}

	private void dissolve(SessionModel s) {
		byId.remove(s.id());
		byPlayer.values().removeIf(v -> v == s);
		absent.values().removeIf(a -> a.session() == s);
	}

	/** Advances all timers. Returns sessions whose automatic shuffle just fired. */
	public List<SessionModel> tick() {
		nowTick++;
		absent.values().removeIf(a -> a.expiresAtTick() < nowTick);
		List<SessionModel> shuffled = new ArrayList<>();
		for (SessionModel s : byId.values()) {
			if (s.tick()) {
				shuffled.add(s);
			}
		}
		return shuffled;
	}
}
