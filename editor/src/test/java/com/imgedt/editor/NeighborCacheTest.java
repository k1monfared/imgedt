package com.imgedt.editor;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class NeighborCacheTest {

    private final List<Runnable> work = new ArrayList<>();
    private final List<String> loaded = new ArrayList<>();
    private final NeighborCache<String, String> cache = new NeighborCache<>(
            work::add, Runnable::run, key -> {
                loaded.add(key);
                return "photo " + key;
            });

    private void runWork() {
        while (!work.isEmpty()) work.remove(0).run();
    }

    @Test
    public void loadsTheNeighboursAheadOfTime() {
        cache.keep(Arrays.asList("a", "c"));
        runWork();
        assertEquals("photo a", cache.get("a"));
        assertEquals("photo c", cache.get("c"));
    }

    @Test
    public void dropsWhatIsNoLongerANeighbourAndKeepsTheRest() {
        cache.keep(Arrays.asList("a", "c"));
        runWork();
        cache.keep(Arrays.asList("c", "e"));
        runWork();
        assertNull(cache.get("a"));
        assertEquals("photo c", cache.get("c"));
        assertEquals(Arrays.asList("a", "c", "e"), loaded);
    }

    @Test
    public void aLoadThatFinishesAfterItStoppedBeingWantedIsThrownAway() {
        cache.keep(Arrays.asList("a"));
        cache.clear();
        runWork();
        assertNull(cache.get("a"));
    }

    @Test
    public void missingNeighboursAtTheEndsAreSkipped() {
        cache.keep(Arrays.asList(null, "b"));
        runWork();
        assertEquals(Arrays.asList("b"), loaded);
    }
}
