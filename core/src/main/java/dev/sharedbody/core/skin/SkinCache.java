package dev.sharedbody.core.skin;

import java.util.LinkedHashMap;
import java.util.Map;

/** Small least-recently-used cache for composed skins. */
public final class SkinCache {
	private final Map<Long, int[]> map;

	public SkinCache(int capacity) {
		this.map = new LinkedHashMap<>(16, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Long, int[]> eldest) {
				return size() > capacity;
			}
		};
	}

	public synchronized int[] get(long key) {
		return map.get(key);
	}

	public synchronized void put(long key, int[] pixels) {
		map.put(key, pixels);
	}

	public synchronized int size() {
		return map.size();
	}
}
