package dev.sharedbody.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Builds random category assignments. Every category has one owner and every
 * player owns at least one. Against a previous assignment it avoids repeated
 * ownership (and repeating the same grouping) whenever that is feasible.
 */
public final class DistributionPlanner {
	/** Allowed group sizes per participant count, from the specification. */
	private static final Map<Integer, List<int[]>> PATTERNS = Map.of(
		2, List.of(new int[]{3, 4}),
		3, List.of(new int[]{2, 2, 3}, new int[]{1, 3, 3}),
		4, List.of(new int[]{1, 2, 2, 2}, new int[]{1, 1, 2, 3}),
		5, List.of(new int[]{1, 1, 1, 2, 2}, new int[]{1, 1, 1, 1, 3}),
		6, List.of(new int[]{1, 1, 1, 1, 1, 2}),
		7, List.of(new int[]{1, 1, 1, 1, 1, 1, 1})
	);

	public static final int MIN_PLAYERS = 2;
	public static final int MAX_PLAYERS = 7;
	private static final int ATTEMPTS = 400;

	private DistributionPlanner() {
	}

	public static List<int[]> patternsFor(int players) {
		List<int[]> p = PATTERNS.get(players);
		if (p == null) {
			throw new IllegalArgumentException("Unsupported participant count: " + players);
		}
		return p;
	}

	public static Assignment plan(List<UUID> players, Assignment previous, RandomGenerator rng) {
		patternsFor(players.size());
		Assignment best = null;
		int bestScore = Integer.MAX_VALUE;

		for (int i = 0; i < ATTEMPTS; i++) {
			Assignment candidate = randomCandidate(players, previous, rng);
			int score = score(candidate, previous, players);
			if (score < bestScore) {
				best = candidate;
				bestScore = score;
				if (score == 0) {
					break;
				}
			}
		}
		return best;
	}

	/** Lower is better: repeated ownership dominates, then an identical grouping. */
	private static int score(Assignment candidate, Assignment previous, List<UUID> players) {
		if (previous == null || !previous.players().equals(candidate.players())) {
			return 0;
		}
		int score = candidate.repeatsFrom(previous) * 10;
		if (candidate.partition().equals(previous.partition())) {
			score += 5;
		}
		return score;
	}

	private static Assignment randomCandidate(List<UUID> players, Assignment previous, RandomGenerator rng) {
		List<int[]> patterns = patternsFor(players.size());
		int[] sizes = patterns.get(rng.nextInt(patterns.size())).clone();
		shuffle(sizes, rng);

		List<UUID> order = new ArrayList<>(players);
		Collections.shuffle(order, asRandom(rng));

		List<Category> cats = new ArrayList<>(List.of(Category.values()));
		Collections.shuffle(cats, asRandom(rng));

		Map<Category, UUID> owners = new EnumMap<>(Category.class);
		if (previous != null && previous.players().equals(new java.util.HashSet<>(players))
			&& fill(cats, 0, order, sizes, new int[order.size()], previous, owners)) {
			return new Assignment(owners);
		}

		owners.clear();
		int next = 0;
		for (int p = 0; p < order.size(); p++) {
			for (int k = 0; k < sizes[p]; k++) {
				owners.put(cats.get(next++), order.get(p));
			}
		}
		return new Assignment(owners);
	}

	/** Randomised backtracking: give each category to a player with room who did not own it before. */
	private static boolean fill(List<Category> cats, int index, List<UUID> order, int[] sizes, int[] used,
	                            Assignment previous, Map<Category, UUID> owners) {
		if (index == cats.size()) {
			return true;
		}
		Category c = cats.get(index);
		for (int p = 0; p < order.size(); p++) {
			if (used[p] >= sizes[p] || order.get(p).equals(previous.ownerOf(c))) {
				continue;
			}
			used[p]++;
			owners.put(c, order.get(p));
			if (fill(cats, index + 1, order, sizes, used, previous, owners)) {
				return true;
			}
			used[p]--;
			owners.remove(c);
		}
		return false;
	}

	private static void shuffle(int[] a, RandomGenerator rng) {
		for (int i = a.length - 1; i > 0; i--) {
			int j = rng.nextInt(i + 1);
			int t = a[i];
			a[i] = a[j];
			a[j] = t;
		}
	}

	private static java.util.Random asRandom(RandomGenerator rng) {
		return new java.util.Random(rng.nextLong());
	}

	/**
	 * Reassigns the categories of a player who left, giving each one to the
	 * remaining player with the fewest categories. Keeps everyone else's
	 * categories untouched so no input is disturbed more than necessary.
	 */
	public static Assignment redistributeLeaver(Assignment current, UUID leaver, List<UUID> remaining, RandomGenerator rng) {
		Map<Category, UUID> owners = new EnumMap<>(current.asMap());
		List<Category> orphans = new ArrayList<>(current.categoriesOf(leaver));
		Collections.shuffle(orphans, asRandom(rng));
		for (Category c : orphans) {
			UUID target = null;
			int least = Integer.MAX_VALUE;
			for (UUID p : remaining) {
				int n = 0;
				for (UUID o : owners.values()) {
					if (o.equals(p)) {
						n++;
					}
				}
				if (n < least) {
					least = n;
					target = p;
				}
			}
			owners.put(c, target);
		}
		return new Assignment(owners);
	}
}
