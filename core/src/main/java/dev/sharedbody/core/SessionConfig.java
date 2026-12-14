package dev.sharedbody.core;

/** Per-session settings. Plain data so it can be stored, copied and tested without Minecraft. */
public final class SessionConfig {
	/** What happens to a leaving or disconnected player's categories. */
	public enum LeavePolicy {
		/** Give only the leaver's categories to the remaining players. */
		REDISTRIBUTE_LEAVER,
		/** Shuffle everything again for the remaining players. */
		FULL_RESHUFFLE
	}

	/** What happens to the body's items when a session ends. */
	public enum EndInventoryPolicy {
		/** Split the items between participants; overflow drops at their feet. */
		DISTRIBUTE,
		/** Drop everything at the body's position. */
		DROP
	}

	public int shuffleMinutes = 10;
	public LeavePolicy leavePolicy = LeavePolicy.REDISTRIBUTE_LEAVER;
	public EndInventoryPolicy endInventoryPolicy = EndInventoryPolicy.DISTRIBUTE;
	/** Seconds a disconnected player can come back and be put straight back in. */
	public int reconnectGraceSeconds = 120;

	public SessionConfig copy() {
		SessionConfig c = new SessionConfig();
		c.shuffleMinutes = shuffleMinutes;
		c.leavePolicy = leavePolicy;
		c.endInventoryPolicy = endInventoryPolicy;
		c.reconnectGraceSeconds = reconnectGraceSeconds;
		return c;
	}
}
