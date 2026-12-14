package dev.sharedbody.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Immutable mapping of every category to exactly one owner. */
public final class Assignment {
	private final Map<Category, UUID> owners;

	public Assignment(Map<Category, UUID> owners) {
		if (owners.size() != Category.COUNT) {
			throw new IllegalArgumentException("Every category needs exactly one owner");
		}
		this.owners = Collections.unmodifiableMap(new EnumMap<>(owners));
	}

	public UUID ownerOf(Category category) {
		return owners.get(category);
	}

	public boolean owns(UUID player, Category category) {
		return player != null && player.equals(owners.get(category));
	}

	public Set<Category> categoriesOf(UUID player) {
		EnumSet<Category> result = EnumSet.noneOf(Category.class);
		for (Map.Entry<Category, UUID> e : owners.entrySet()) {
			if (e.getValue().equals(player)) {
				result.add(e.getKey());
			}
		}
		return result;
	}

	public Set<UUID> players() {
		return new HashSet<>(owners.values());
	}

	public Map<Category, UUID> asMap() {
		return owners;
	}

	/** The grouping of categories by owner, ignoring who owns which group. */
	public Set<Set<Category>> partition() {
		Set<Set<Category>> groups = new HashSet<>();
		for (UUID p : players()) {
			groups.add(categoriesOf(p));
		}
		return groups;
	}

	/** Number of categories owned by the same player in both assignments. */
	public int repeatsFrom(Assignment other) {
		int n = 0;
		for (Category c : Category.values()) {
			if (owners.get(c).equals(other.owners.get(c))) {
				n++;
			}
		}
		return n;
	}

	public List<Integer> shape() {
		List<Integer> sizes = new ArrayList<>();
		for (UUID p : players()) {
			sizes.add(categoriesOf(p).size());
		}
		Collections.sort(sizes);
		return sizes;
	}
}
