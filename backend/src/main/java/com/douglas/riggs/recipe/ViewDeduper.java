package com.douglas.riggs.recipe;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Decides which view requests count: not bots, and not a repeat of the same client viewing the same
 * recipe within the window (so refreshing the page does not inflate the count). In memory and
 * bounded, so it resets on restart and with several instances each keeps its own memory; that is fine
 * for ranking, which only needs approximate counts.
 */
class ViewDeduper {

    private static final Pattern BOT = Pattern.compile(
            "bot|crawl|spider|slurp|curl|wget|python-requests|httpclient|headless|preview|monitor|uptime",
            Pattern.CASE_INSENSITIVE);

    private final Duration window;
    private final int maxEntries;
    private final Map<String, Instant> seen;

    ViewDeduper(Duration window, int maxEntries) {
        this.window = window;
        this.maxEntries = maxEntries;
        // access order is not needed: entries are only inserted/updated at most once per window
        this.seen = new LinkedHashMap<>();
    }

    static boolean looksLikeBot(String userAgent) {
        return userAgent == null || userAgent.isBlank() || BOT.matcher(userAgent).find();
    }

    /** @return true if this view should be counted */
    synchronized boolean shouldCount(String client, long recipeId, Instant now) {
        String key = client + "|" + recipeId;
        Instant last = seen.get(key);
        if (last != null && last.plus(window).isAfter(now)) {
            return false;
        }
        seen.remove(key);
        seen.put(key, now); // re-insert so insertion order is oldest-first
        if (seen.size() > maxEntries) {
            evict(now);
        }
        return true;
    }

    /** Drops the oldest entries (insertion order) until the map is back under its limit, expired ones first. */
    private void evict(Instant now) {
        var it = seen.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            boolean expired = !e.getValue().plus(window).isAfter(now);
            if (expired || seen.size() > maxEntries) {
                it.remove();
            } else {
                break; // oldest remaining is still fresh and we are under the limit
            }
        }
    }
}
