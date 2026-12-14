package dev.sharedbody.core;

import static org.junit.jupiter.api.Assertions.*;

import dev.sharedbody.core.skin.BodyRegion;
import dev.sharedbody.core.skin.SkinCache;
import dev.sharedbody.core.skin.SkinComposer;
import dev.sharedbody.core.skin.SkinSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SkinComposerTest {
	private static SkinSource solid(int color, boolean slim, int height) {
		int[] px = new int[64 * height];
		java.util.Arrays.fill(px, 0xFF000000 | color);
		return new SkinSource(px, 64, height, slim);
	}

	private static int at(int[] px, int x, int y) {
		return px[y * 64 + x];
	}

	@Test
	void everyRegionComesFromItsOwner() {
		for (int n = 2; n <= 7; n++) {
			List<UUID> ids = new ArrayList<>();
			Map<UUID, SkinSource> skins = new HashMap<>();
			for (int i = 0; i < n; i++) {
				UUID id = UUID.randomUUID();
				ids.add(id);
				skins.put(id, solid(0x101010 * (i + 1), false, 64));
			}
			Assignment a = DistributionPlanner.plan(ids, null, new Random(n));
			int[] out = SkinComposer.compose(a, skins);
			assertEquals(64 * 64, out.length);
			int[][] probes = {{8, 8, 0}, {20, 20, 1}, {44, 20, 2}, {36, 52, 3}, {4, 20, 4}, {20, 52, 5}};
			BodyRegion[] regions = BodyRegion.values();
			for (int i = 0; i < regions.length; i++) {
				UUID owner = a.ownerOf(regions[i].category());
				assertEquals(skins.get(owner).argb()[0], at(out, probes[i][0], probes[i][1]), "region " + regions[i] + " with " + n + " players");
			}
		}
	}

	@Test
	void legacySkinGetsMirroredLimbs() {
		int[] px = new int[64 * 32];
		px[(20) * 64 + 44] = 0xFFFF0000; // right arm front pixel
		SkinSource legacy = new SkinSource(px, 64, 32, false);
		int[] atlas = SkinComposer.normalize(legacy);
		assertEquals(64 * 64, atlas.length);
		assertEquals(0xFFFF0000, atlas[20 * 64 + 44]);
		// front face of the arm lands on the left arm block, flipped horizontally: x 44 -> 32+4+(3-0)
		assertEquals(0xFFFF0000, atlas[(48 + 4) * 64 + 32 + 4 + 3]);
	}

	@Test
	void slimArmsAreWidened() {
		int[] px = new int[64 * 64];
		for (int y = 20; y < 32; y++) {
			px[y * 64 + 44] = 0xFF00FF00;
			px[y * 64 + 45] = 0xFF0000FF;
			px[y * 64 + 46] = 0xFFFF00FF;
		}
		int[] atlas = SkinComposer.normalize(new SkinSource(px, 64, 64, true));
		assertEquals(0xFF00FF00, atlas[24 * 64 + 44]);
		assertEquals(0xFF0000FF, atlas[24 * 64 + 46]);
		assertEquals(0xFFFF00FF, atlas[24 * 64 + 47]);
	}

	@Test
	void brokenSkinFallsBackToColour() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		Assignment as = DistributionPlanner.plan(List.of(a, b), null, new Random(1));
		Map<UUID, SkinSource> skins = new HashMap<>();
		skins.put(a, new SkinSource(new int[3], 8, 8, false));
		int[] out = SkinComposer.compose(as, skins);
		assertEquals(64 * 64, out.length);
		assertNotEquals(0, at(out, 8, 8));
		assertNotEquals(0, at(out, 20, 20));
	}

	@Test
	void cacheKeyChangesWithAssignmentAndSkins() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		Map<UUID, SkinSource> skins = new HashMap<>(Map.of(a, solid(0x111111, false, 64), b, solid(0x222222, false, 64)));
		Random rng = new Random(5);
		Assignment first = DistributionPlanner.plan(List.of(a, b), null, rng);
		Assignment second = DistributionPlanner.plan(List.of(a, b), first, rng);
		long k1 = SkinComposer.cacheKey(first, skins);
		assertEquals(k1, SkinComposer.cacheKey(first, skins));
		assertNotEquals(k1, SkinComposer.cacheKey(second, skins));
		skins.put(a, solid(0x333333, false, 64));
		assertNotEquals(k1, SkinComposer.cacheKey(first, skins));
	}

	@Test
	void cacheEvictsOldest() {
		SkinCache cache = new SkinCache(2);
		cache.put(1, new int[1]);
		cache.put(2, new int[1]);
		cache.get(1);
		cache.put(3, new int[1]);
		assertNotNull(cache.get(1));
		assertNull(cache.get(2));
		assertEquals(2, cache.size());
	}
}
