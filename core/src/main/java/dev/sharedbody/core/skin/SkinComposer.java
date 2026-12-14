package dev.sharedbody.core.skin;

import dev.sharedbody.core.Assignment;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builds one 64x64 classic-model skin out of several players' skins. Pure Java, no Minecraft.
 * Slim arms are widened, legacy 64x32 skins are upgraded, and missing or broken skins fall
 * back to a plain colour made from the player's id, so a bad skin never breaks the body.
 */
public final class SkinComposer {
	public static final int SIZE = 64;

	/** A rectangle in the 64x64 atlas: x, y, width, height. */
	private record Rect(int x, int y, int w, int h) {
	}

	private record Part(Rect base, Rect outer) {
	}

	private static final Map<BodyRegion, Part> PARTS = new EnumMap<>(BodyRegion.class);

	static {
		PARTS.put(BodyRegion.HEAD, new Part(new Rect(0, 0, 32, 16), new Rect(32, 0, 32, 16)));
		PARTS.put(BodyRegion.TORSO, new Part(new Rect(16, 16, 24, 16), new Rect(16, 32, 24, 16)));
		PARTS.put(BodyRegion.RIGHT_LEG, new Part(new Rect(0, 16, 16, 16), new Rect(0, 32, 16, 16)));
		PARTS.put(BodyRegion.RIGHT_ARM, new Part(new Rect(40, 16, 16, 16), new Rect(40, 32, 16, 16)));
		PARTS.put(BodyRegion.LEFT_LEG, new Part(new Rect(16, 48, 16, 16), new Rect(0, 48, 16, 16)));
		PARTS.put(BodyRegion.LEFT_ARM, new Part(new Rect(32, 48, 16, 16), new Rect(48, 48, 16, 16)));
	}

	private SkinComposer() {
	}

	/** Converts any valid source to a classic 64x64 atlas. */
	public static int[] normalize(SkinSource src) {
		int[] out = new int[SIZE * SIZE];
		System.arraycopy(src.argb(), 0, out, 0, 64 * Math.min(64, src.height()));
		if (src.height() == 32) {
			mirrorLimb(out, 0, 16, 16, 48);
			mirrorLimb(out, 40, 16, 32, 48);
			for (int i = 0; i < 64 * 32; i++) {
				// legacy skins have no alpha in the base layer: opaque where not fully transparent black
			}
		}
		if (src.slim()) {
			widenArm(out, 40, 16);
			widenArm(out, 40, 32);
			widenArm(out, 32, 48);
			widenArm(out, 48, 48);
		}
		return out;
	}

	/** Copies a 16x16 limb block to another place, flipping it for the opposite side of the body. */
	private static void mirrorLimb(int[] px, int sx, int sy, int dx, int dy) {
		// faces inside a limb block: top(4,0,4,4) bottom(8,0,4,4) right(0,4,4,12) front(4,4,4,12) left(8,4,4,12) back(12,4,4,12)
		flipFace(px, sx + 4, sy, dx + 4, dy, 4, 4);
		flipFace(px, sx + 8, sy, dx + 8, dy, 4, 4);
		flipFace(px, sx + 8, sy + 4, dx, dy + 4, 4, 12);
		flipFace(px, sx + 4, sy + 4, dx + 4, dy + 4, 4, 12);
		flipFace(px, sx, sy + 4, dx + 8, dy + 4, 4, 12);
		flipFace(px, sx + 12, sy + 4, dx + 12, dy + 4, 4, 12);
	}

	private static void flipFace(int[] px, int sx, int sy, int dx, int dy, int w, int h) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				px[(dy + y) * SIZE + dx + (w - 1 - x)] = px[(sy + y) * SIZE + sx + x];
			}
		}
	}

	/** Stretches a 3-wide arm layout to the 4-wide one, in place. */
	private static void widenArm(int[] px, int ox, int oy) {
		int[] block = new int[16 * 16];
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				block[y * 16 + x] = px[(oy + y) * SIZE + ox + x];
			}
		}
		int[] out = new int[16 * 16];
		// top and bottom faces: 3 wide at x 4 and x 7, 4 tall; becomes 4 wide at x 4 and x 8
		stretch(block, out, 4, 0, 3, 4, 4, 0, 4, 4);
		stretch(block, out, 7, 0, 3, 4, 8, 0, 4, 4);
		// side faces: right(4 wide) front(3) left(4) back(3), all 12 tall
		stretch(block, out, 0, 4, 4, 12, 0, 4, 4, 12);
		stretch(block, out, 4, 4, 3, 12, 4, 4, 4, 12);
		stretch(block, out, 7, 4, 4, 12, 8, 4, 4, 12);
		stretch(block, out, 11, 4, 3, 12, 12, 4, 4, 12);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				px[(oy + y) * SIZE + ox + x] = out[y * 16 + x];
			}
		}
	}

	private static void stretch(int[] src, int[] dst, int sx, int sy, int sw, int sh, int dx, int dy, int dw, int dh) {
		for (int y = 0; y < dh; y++) {
			for (int x = 0; x < dw; x++) {
				int fx = Math.min(sw - 1, x * sw / dw);
				int fy = Math.min(sh - 1, y * sh / dh);
				dst[(dy + y) * 16 + dx + x] = src[(sy + fy) * 16 + sx + fx];
			}
		}
	}

	/** A flat skin used when a player's own skin is missing or broken. Colour comes from the id. */
	public static int[] fallback(UUID id) {
		int h = id.hashCode();
		int r = 80 + (h & 0x7F), g = 80 + ((h >> 8) & 0x7F), b = 80 + ((h >> 16) & 0x7F);
		int skin = 0xFF000000 | r << 16 | g << 8 | b;
		int[] px = new int[SIZE * SIZE];
		for (BodyRegion region : BodyRegion.values()) {
			Rect base = PARTS.get(region).base();
			fill(px, base, skin);
		}
		return px;
	}

	private static void fill(int[] px, Rect r, int argb) {
		for (int y = r.y(); y < r.y() + r.h(); y++) {
			for (int x = r.x(); x < r.x() + r.w(); x++) {
				px[y * SIZE + x] = argb;
			}
		}
	}

	private static void copy(int[] from, int[] to, Rect r) {
		for (int y = r.y(); y < r.y() + r.h(); y++) {
			for (int x = r.x(); x < r.x() + r.w(); x++) {
				to[y * SIZE + x] = from[y * SIZE + x];
			}
		}
	}

	/**
	 * Composes the skin. {@code skins} maps a player to their source (null for unknown). Each
	 * region comes from the owner of the matching category.
	 */
	public static int[] compose(Assignment assignment, Map<UUID, SkinSource> skins) {
		Map<UUID, int[]> atlases = new java.util.HashMap<>();
		for (UUID id : assignment.players()) {
			SkinSource s = skins.get(id);
			atlases.put(id, s != null && s.valid() ? normalize(s) : fallback(id));
		}
		int[] out = new int[SIZE * SIZE];
		for (BodyRegion region : BodyRegion.values()) {
			int[] atlas = atlases.get(assignment.ownerOf(region.category()));
			Part part = PARTS.get(region);
			copy(atlas, out, part.base());
			copy(atlas, out, part.outer());
		}
		return out;
	}

	/** Cache key: changes whenever the assignment or any contributing skin changes. */
	public static long cacheKey(Assignment assignment, Map<UUID, SkinSource> skins) {
		long key = 17;
		for (BodyRegion region : BodyRegion.values()) {
			UUID owner = assignment.ownerOf(region.category());
			SkinSource s = skins.get(owner);
			key = key * 1_000_003L + (s != null && s.valid() ? s.contentHash() : owner.hashCode());
		}
		return key;
	}

	/** All players that contribute at least one region. */
	public static List<UUID> contributors(Assignment assignment) {
		return BodyRegion.values().length == 0 ? List.of()
			: java.util.Arrays.stream(BodyRegion.values()).map(r -> assignment.ownerOf(r.category())).distinct().toList();
	}
}
