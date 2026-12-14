package dev.sharedbody.core;

import java.util.UUID;

/**
 * Decides whether an incoming control packet may affect the body. A packet is
 * accepted only if the sender owns the category in the current ownership epoch
 * and the packet is newer than the last accepted one from that sender.
 */
public final class InputGate {
	public enum Verdict { ACCEPT, NOT_OWNER, STALE_EPOCH, STALE_SEQUENCE }

	private int lastSequence = -1;

	public Verdict check(Assignment assignment, int currentEpoch, UUID sender, Category category, int epoch, int sequence) {
		if (epoch != currentEpoch) {
			return Verdict.STALE_EPOCH;
		}
		if (!assignment.owns(sender, category)) {
			return Verdict.NOT_OWNER;
		}
		if (sequence <= lastSequence) {
			return Verdict.STALE_SEQUENCE;
		}
		lastSequence = sequence;
		return Verdict.ACCEPT;
	}

	/** Called on ownership change so a fresh sequence from the new owner is accepted. */
	public void reset() {
		lastSequence = -1;
	}
}
