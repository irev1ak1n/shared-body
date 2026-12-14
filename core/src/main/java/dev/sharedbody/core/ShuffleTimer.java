package dev.sharedbody.core;

/** Tick-based countdown for automatic shuffling. A zero interval means disabled. */
public final class ShuffleTimer {
	public static final int TICKS_PER_MINUTE = 20 * 60;
	public static final long DEFAULT_INTERVAL_TICKS = 10L * TICKS_PER_MINUTE;

	private long intervalTicks = DEFAULT_INTERVAL_TICKS;
	private long remaining = DEFAULT_INTERVAL_TICKS;

	public boolean enabled() {
		return intervalTicks > 0;
	}

	public long intervalTicks() {
		return intervalTicks;
	}

	public long remainingTicks() {
		return enabled() ? remaining : -1;
	}

	public void setIntervalTicks(long ticks) {
		this.intervalTicks = Math.max(0, ticks);
		this.remaining = this.intervalTicks;
	}

	public void reset() {
		this.remaining = intervalTicks;
	}

	/** Advances one tick; returns true exactly when a shuffle is due. */
	public boolean tick() {
		if (!enabled()) {
			return false;
		}
		if (--remaining <= 0) {
			remaining = intervalTicks;
			return true;
		}
		return false;
	}
}
