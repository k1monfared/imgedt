package com.imgedt.editor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Loads the photos on either side of the one being edited ahead of time, so a swipe
 * can show the next one at once. Holds only what {@link #keep} last asked for.
 * Call every method from the thread that {@code results} delivers to.
 */
final class NeighborCache<K, V> {

    interface Loader<K, V> {
        /** The value for {@code key}, or null if it can't be loaded. */
        V load(K key);
    }

    private final Executor background;
    private final Executor results;
    private final Loader<K, V> loader;
    private final Set<K> wanted = new HashSet<>();
    private final Set<K> loading = new HashSet<>();
    private final Map<K, V> values = new HashMap<>();

    NeighborCache(Executor background, Executor results, Loader<K, V> loader) {
        this.background = background;
        this.results = results;
        this.loader = loader;
    }

    /** Keeps exactly these (nulls are skipped), loading the ones not held yet. */
    void keep(List<K> keys) {
        wanted.clear();
        for (K key : keys) {
            if (key != null) wanted.add(key);
        }
        values.keySet().retainAll(wanted);
        for (final K key : keys) {
            if (key == null || values.containsKey(key) || !loading.add(key)) continue;
            background.execute(() -> {
                final V value = loader.load(key);
                results.execute(() -> {
                    loading.remove(key);
                    if (value != null && wanted.contains(key)) values.put(key, value);
                });
            });
        }
    }

    V get(K key) {
        return values.get(key);
    }

    /** Forgets one value, because its photo changed. */
    void drop(K key) {
        values.remove(key);
    }

    void clear() {
        wanted.clear();
        values.clear();
    }
}
