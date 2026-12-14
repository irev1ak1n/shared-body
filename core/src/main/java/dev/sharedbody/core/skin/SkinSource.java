package dev.sharedbody.core.skin;

import java.util.Arrays;

/** One player's skin as ARGB pixels. Accepts the modern 64x64 and the legacy 64x32 layouts. */
public record SkinSource(int[] argb, int width, int height, boolean slim) {
	public boolean valid() {
		return argb != null && width == 64 && (height == 64 || height == 32) && argb.length == width * height;
	}

	/** Stable id used for caching. */
	public int contentHash() {
		return 31 * Arrays.hashCode(argb) + (slim ? 1 : 0);
	}
}
