package com.snidel.store.shared.cache;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tiny bounded in-memory TTL cache safe for Render Free 512MB RAM (no Redis dependency).
 * Uses a private lock object instead of synchronizing on concurrent collections (SpotBugs clean).
 */
public final class BoundedTtlCache<V> {

    private final int maxEntries;
    private final long ttlMillis;
    private final Object lock = new Object();
    private final LinkedHashMap<String, Entry<V>> entries;

    public BoundedTtlCache(int maxEntries, long ttlMillis) {
        this.maxEntries = Math.max(1, maxEntries);
        this.ttlMillis = Math.max(1_000L, ttlMillis);
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Entry<V>> eldest) {
                return size() > BoundedTtlCache.this.maxEntries;
            }
        };
    }

    public V getOrLoad(String key, Supplier<V> loader) {
        long now = Instant.now().toEpochMilli();
        synchronized (lock) {
            Entry<V> cached = entries.get(key);
            if (cached != null && cached.expiresAtMillis() > now) {
                return cached.value();
            }
        }
        V loaded = loader.get();
        synchronized (lock) {
            entries.put(key, new Entry<>(loaded, Instant.now().toEpochMilli() + ttlMillis));
        }
        return loaded;
    }

    public void evictAll() {
        synchronized (lock) {
            entries.clear();
        }
    }

    public void evict(String key) {
        synchronized (lock) {
            entries.remove(key);
        }
    }

    private record Entry<V>(V value, long expiresAtMillis) {}
}
