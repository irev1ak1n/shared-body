package dev.sharedbody.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DistributionPlannerTest {
	private static List<UUID> players(int n) {
		List<UUID> list = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			list.add(UUID.randomUUID());
		}
		return list;
	}

	@Test
	void everyCountProducesValidAssignments() {
		Random rng = new Random(1);
		for (int n = 2; n <= 7; n++) {
			List<UUID> ps = players(n);
			Assignment prev = null;
			for (int i = 0; i < 300; i++) {
				Assignment a = DistributionPlanner.plan(ps, prev, rng);
				for (Category c : Category.values()) {
					assertNotNull(a.ownerOf(c));
					assertTrue(ps.contains(a.ownerOf(c)));
				}
				for (UUID p : ps) {
					assertFalse(a.categoriesOf(p).isEmpty(), "player without category, n=" + n);
				}
				assertTrue(isAllowedShape(n, a.shape()), "bad shape " + a.shape() + " for n=" + n);
				prev = a;
			}
		}
	}

	private static boolean isAllowedShape(int n, List<Integer> shape) {
		for (int[] p : DistributionPlanner.patternsFor(n)) {
			List<Integer> sorted = new ArrayList<>();
			for (int s : p) sorted.add(s);
			sorted.sort(null);
			if (sorted.equals(shape)) return true;
		}
		return false;
	}

	@Test
	void avoidsRepeatedOwnershipWhenFeasible() {
		Random rng = new Random(7);
		for (int n = 2; n <= 6; n++) {
			List<UUID> ps = players(n);
			Assignment prev = DistributionPlanner.plan(ps, null, rng);
			int violations = 0;
			for (int i = 0; i < 200; i++) {
				Assignment next = DistributionPlanner.plan(ps, prev, rng);
				if (next.repeatsFrom(prev) > 0) violations++;
				prev = next;
			}
			assertEquals(0, violations, "repeat ownership for n=" + n);
		}
	}

	@Test
	void sevenPlayersAlwaysOneEach() {
		Random rng = new Random(3);
		List<UUID> ps = players(7);
		Assignment prev = null;
		for (int i = 0; i < 50; i++) {
			Assignment a = DistributionPlanner.plan(ps, prev, rng);
			assertEquals(7, a.players().size());
			prev = a;
		}
	}

	@Test
	void doesNotJustSwapWholeGroups() {
		Random rng = new Random(11);
		List<UUID> ps = players(4);
		Assignment prev = DistributionPlanner.plan(ps, null, rng);
		for (int i = 0; i < 100; i++) {
			Assignment next = DistributionPlanner.plan(ps, prev, rng);
			assertNotEquals(prev.partition(), next.partition());
			prev = next;
		}
	}

	@Test
	void leaverCategoriesAreRedistributed() {
		Random rng = new Random(5);
		List<UUID> ps = players(4);
		Assignment a = DistributionPlanner.plan(ps, null, rng);
		UUID leaver = ps.get(0);
		List<UUID> rest = new ArrayList<>(ps);
		rest.remove(leaver);
		Assignment b = DistributionPlanner.redistributeLeaver(a, leaver, rest, rng);
		assertFalse(b.players().contains(leaver));
		for (UUID p : rest) assertFalse(b.categoriesOf(p).isEmpty());
	}

	@Test
	void gateRejectsNonOwnerStaleEpochAndStaleSequence() {
		List<UUID> ps = players(2);
		Assignment a = DistributionPlanner.plan(ps, null, new Random(2));
		Category c = Category.MOVEMENT;
		UUID owner = a.ownerOf(c);
		UUID other = ps.get(0).equals(owner) ? ps.get(1) : ps.get(0);
		InputGate gate = new InputGate();
		assertEquals(InputGate.Verdict.NOT_OWNER, gate.check(a, 1, other, c, 1, 1));
		assertEquals(InputGate.Verdict.STALE_EPOCH, gate.check(a, 2, owner, c, 1, 1));
		assertEquals(InputGate.Verdict.ACCEPT, gate.check(a, 1, owner, c, 1, 5));
		assertEquals(InputGate.Verdict.STALE_SEQUENCE, gate.check(a, 1, owner, c, 1, 5));
		assertEquals(InputGate.Verdict.STALE_SEQUENCE, gate.check(a, 1, owner, c, 1, 3));
		assertEquals(InputGate.Verdict.ACCEPT, gate.check(a, 1, owner, c, 1, 6));
	}

	@Test
	void timerFiresAndCanBeDisabled() {
		ShuffleTimer t = new ShuffleTimer();
		t.setIntervalTicks(3);
		assertFalse(t.tick());
		assertFalse(t.tick());
		assertTrue(t.tick());
		assertFalse(t.tick());
		t.setIntervalTicks(0);
		for (int i = 0; i < 10; i++) assertFalse(t.tick());
		assertEquals(-1, t.remainingTicks());
	}
}
