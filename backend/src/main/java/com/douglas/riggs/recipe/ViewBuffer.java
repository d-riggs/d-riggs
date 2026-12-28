package com.douglas.riggs.recipe;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts views in memory so a page view never costs a database write. {@link #drain()} hands the
 * counts to the flusher. Increments and removals both go through ConcurrentHashMap's atomic
 * operations, so a view recorded during a drain lands in either this flush or the next, never lost.
 */
class ViewBuffer {

    record Key(long recipeId, LocalDate day) {
    }

    private final ConcurrentHashMap<Key, Integer> counts = new ConcurrentHashMap<>();

    void add(long recipeId, LocalDate day) {
        add(new Key(recipeId, day), 1);
    }

    void add(Key key, int n) {
        counts.merge(key, n, Integer::sum);
    }

    /** Removes and returns everything counted so far. */
    Map<Key, Integer> drain() {
        Map<Key, Integer> out = new HashMap<>();
        for (Key key : counts.keySet()) {
            Integer n = counts.remove(key);
            if (n != null) {
                out.put(key, n);
            }
        }
        return out;
    }

    int pendingKeys() {
        return counts.size();
    }
}
