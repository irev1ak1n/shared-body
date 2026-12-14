package dev.sharedbody.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Pure state machine for one session: who is in it, who is invited, and who owns
 * which category. The Minecraft layer applies the results to the world.
 */
public final class SessionModel {
	public enum State { LOBBY, RUNNING, ENDED }

	/** Result of a change that may have altered ownership. */
	public enum Change { NONE, REASSIGNED, ENDED }

	private final UUID id = UUID.randomUUID();
	private final String name;
	private final RandomGenerator rng;
	private final Set<UUID> participants = new LinkedHashSet<>();
	private final Set<UUID> invited = new LinkedHashSet<>();
	private final ShuffleTimer timer = new ShuffleTimer();
	private final SessionConfig config;

	private UUID host;
	private State state = State.LOBBY;
	private Assignment assignment;
	private int epoch;

	public SessionModel(String name, UUID host, SessionConfig config, RandomGenerator rng) {
		this.name = name;
		this.host = host;
		this.config = config;
		this.rng = rng;
		this.participants.add(host);
		this.timer.setIntervalTicks((long) config.shuffleMinutes * ShuffleTimer.TICKS_PER_MINUTE);
	}

	public UUID id() { return id; }
	public String name() { return name; }
	public UUID host() { return host; }
	public State state() { return state; }
	public Assignment assignment() { return assignment; }
	public int epoch() { return epoch; }
	public SessionConfig config() { return config; }
	public ShuffleTimer timer() { return timer; }
	public Set<UUID> invited() { return Set.copyOf(invited); }
	public List<UUID> participants() { return new ArrayList<>(participants); }
	public boolean has(UUID player) { return participants.contains(player); }
	public int size() { return participants.size(); }
	public boolean isRunning() { return state == State.RUNNING; }

	public boolean invite(UUID player) {
		if (state == State.ENDED || participants.contains(player)) {
			return false;
		}
		return invited.add(player);
	}

	public boolean isInvited(UUID player) {
		return invited.contains(player);
	}

	/** Returns the reason it failed, or null on success. A running session reshuffles for the new count. */
	public String join(UUID player) {
		if (state == State.ENDED) {
			return "That session has ended";
		}
		if (participants.contains(player)) {
			return "Already in this session";
		}
		if (!invited.contains(player)) {
			return "You are not invited to this session";
		}
		if (participants.size() >= DistributionPlanner.MAX_PLAYERS) {
			return "The session is full";
		}
		invited.remove(player);
		participants.add(player);
		if (state == State.RUNNING) {
			reshuffle();
		}
		return null;
	}

	/** Returns the reason it failed, or null on success. */
	public String start() {
		if (state != State.LOBBY) {
			return "The session is already running";
		}
		if (participants.size() < DistributionPlanner.MIN_PLAYERS) {
			return "At least " + DistributionPlanner.MIN_PLAYERS + " players are needed";
		}
		state = State.RUNNING;
		assignment = DistributionPlanner.plan(participants(), null, rng);
		epoch = 1;
		timer.reset();
		return null;
	}

	/** Manual or timer shuffle. Returns false if the session is not running. */
	public boolean shuffle() {
		if (state != State.RUNNING) {
			return false;
		}
		reshuffle();
		return true;
	}

	private void reshuffle() {
		assignment = DistributionPlanner.plan(participants(), assignment, rng);
		epoch++;
		timer.reset();
	}

	/** Advances the timer; true when the automatic shuffle just happened. */
	public boolean tick() {
		if (state == State.RUNNING && timer.tick()) {
			reshuffle();
			return true;
		}
		return false;
	}

	public void setShuffleMinutes(int minutes) {
		config.shuffleMinutes = Math.max(0, minutes);
		timer.setIntervalTicks((long) config.shuffleMinutes * ShuffleTimer.TICKS_PER_MINUTE);
	}

	/** A player leaves or disconnects. Hands the host role on if needed. */
	public Change remove(UUID player) {
		if (!participants.remove(player)) {
			invited.remove(player);
			return Change.NONE;
		}
		if (state == State.RUNNING && participants.size() < DistributionPlanner.MIN_PLAYERS) {
			state = State.ENDED;
			return Change.ENDED;
		}
		if (participants.isEmpty()) {
			state = State.ENDED;
			return Change.ENDED;
		}
		if (player.equals(host)) {
			host = participants.iterator().next();
		}
		if (state != State.RUNNING) {
			return Change.NONE;
		}
		if (config.leavePolicy == SessionConfig.LeavePolicy.FULL_RESHUFFLE) {
			Assignment old = assignment;
			assignment = DistributionPlanner.plan(participants(), null, rng);
			if (old != null && assignment.partition().equals(old.partition())) {
				assignment = DistributionPlanner.plan(participants(), null, rng);
			}
		} else {
			assignment = DistributionPlanner.redistributeLeaver(assignment, player, participants(), rng);
		}
		epoch++;
		timer.reset();
		return Change.REASSIGNED;
	}

	public void end() {
		state = State.ENDED;
	}
}
