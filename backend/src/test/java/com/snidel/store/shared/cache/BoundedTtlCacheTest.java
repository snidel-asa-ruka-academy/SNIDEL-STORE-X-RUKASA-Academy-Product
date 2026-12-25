package com.snidel.store.shared.cache;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class BoundedTtlCacheTest {

    @Test
    void cacheHitAvoidsReloading() {
        BoundedTtlCache<String> cache = new BoundedTtlCache<>(10, 60_000L);
        AtomicInteger loads = new AtomicInteger();

        String first = cache.getOrLoad("key", () -> "value-" + loads.incrementAndGet());
        String second = cache.getOrLoad("key", () -> "value-" + loads.incrementAndGet());

        assertThat(first).isEqualTo("value-1");
        assertThat(second).isEqualTo("value-1");
        assertThat(loads).hasValue(1);
    }

    @Test
    void evictAllForcesReload() {
        BoundedTtlCache<String> cache = new BoundedTtlCache<>(10, 60_000L);
        AtomicInteger loads = new AtomicInteger();

        cache.getOrLoad("key", () -> "value-" + loads.incrementAndGet());
        cache.evictAll();
        String reloaded = cache.getOrLoad("key", () -> "value-" + loads.incrementAndGet());

        assertThat(reloaded).isEqualTo("value-2");
        assertThat(loads).hasValue(2);
    }

    @Test
    void evictSingleKeyForcesReloadOnlyForThatKey() {
        BoundedTtlCache<String> cache = new BoundedTtlCache<>(10, 60_000L);
        AtomicInteger loads = new AtomicInteger();

        cache.getOrLoad("a", () -> "a-" + loads.incrementAndGet());
        cache.getOrLoad("b", () -> "b-" + loads.incrementAndGet());
        cache.evict("a");

        assertThat(cache.getOrLoad("a", () -> "a-" + loads.incrementAndGet())).isEqualTo("a-3");
        assertThat(cache.getOrLoad("b", () -> "b-" + loads.incrementAndGet())).isEqualTo("b-2");
        assertThat(loads).hasValue(3);
    }

    @Test
    void maxEntriesBoundDropsOldestEntry() {
        BoundedTtlCache<String> cache = new BoundedTtlCache<>(2, 60_000L);
        AtomicInteger loads = new AtomicInteger();

        cache.getOrLoad("a", () -> "a-" + loads.incrementAndGet());
        cache.getOrLoad("b", () -> "b-" + loads.incrementAndGet());
        cache.getOrLoad("c", () -> "c-" + loads.incrementAndGet());

        // "a" was the eldest and must have been dropped, so it reloads.
        String reloadedA = cache.getOrLoad("a", () -> "a-" + loads.incrementAndGet());
        assertThat(reloadedA).isEqualTo("a-4");

        // "b" and "c" should still be cached (only "a" was evicted on insert of "c").
        assertThat(cache.getOrLoad("c", () -> "c-" + loads.incrementAndGet())).isEqualTo("c-3");
        assertThat(loads).hasValue(4);
    }
}
