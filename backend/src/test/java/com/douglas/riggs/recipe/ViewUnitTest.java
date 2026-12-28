package com.douglas.riggs.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class ViewUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 13);

    @Test
    void bufferSumsPerRecipeAndDayAndDrainEmptiesIt() {
        ViewBuffer b = new ViewBuffer();
        b.add(1, DAY);
        b.add(1, DAY);
        b.add(1, DAY.plusDays(1));
        b.add(2, DAY);

        var drained = b.drain();
        assertThat(drained).containsEntry(new ViewBuffer.Key(1, DAY), 2)
                .containsEntry(new ViewBuffer.Key(1, DAY.plusDays(1)), 1)
                .containsEntry(new ViewBuffer.Key(2, DAY), 1);
        assertThat(b.drain()).isEmpty();
    }

    @Test
    void noViewIsLostWhileDrainingConcurrently() throws Exception {
        ViewBuffer b = new ViewBuffer();
        int threads = 8, perThread = 20_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                for (int i = 0; i < perThread; i++) {
                    b.add(i % 5, DAY);
                }
            });
        }
        long drainedTotal = 0;
        List<Integer> parts = new ArrayList<>();
        while (!pool.isTerminated() && parts.size() < 100_000) {
            drainedTotal += b.drain().values().stream().mapToInt(Integer::intValue).sum();
            pool.shutdown();
            if (pool.awaitTermination(1, TimeUnit.MILLISECONDS)) {
                break;
            }
            parts.add(1);
        }
        pool.awaitTermination(30, TimeUnit.SECONDS);
        drainedTotal += b.drain().values().stream().mapToInt(Integer::intValue).sum();
        assertThat(drainedTotal).isEqualTo((long) threads * perThread);
    }

    @Test
    void repeatViewsWithinTheWindowAreNotCounted() {
        var d = new ViewDeduper(Duration.ofMinutes(30), 100);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");

        assertThat(d.shouldCount("1.2.3.4", 7, t0)).isTrue();
        assertThat(d.shouldCount("1.2.3.4", 7, t0.plusSeconds(60))).isFalse();
        assertThat(d.shouldCount("1.2.3.4", 8, t0.plusSeconds(60))).as("different recipe").isTrue();
        assertThat(d.shouldCount("5.6.7.8", 7, t0.plusSeconds(60))).as("different client").isTrue();
        assertThat(d.shouldCount("1.2.3.4", 7, t0.plus(Duration.ofMinutes(31)))).as("window passed").isTrue();
    }

    @Test
    void dedupeMemoryIsBounded() {
        var d = new ViewDeduper(Duration.ofHours(1), 10);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");
        for (int i = 0; i < 1000; i++) {
            d.shouldCount("client" + i, 1, t0.plusSeconds(i));
        }
        // the oldest entries were forgotten, so an early client counts again; a recent one does not
        assertThat(d.shouldCount("client0", 1, t0.plusSeconds(1001))).isTrue();
        assertThat(d.shouldCount("client999", 1, t0.plusSeconds(1001))).isFalse();
    }

    @Test
    void botsAndMissingUserAgentsAreRecognised() {
        assertThat(ViewDeduper.looksLikeBot("Mozilla/5.0 (compatible; Googlebot/2.1)")).isTrue();
        assertThat(ViewDeduper.looksLikeBot("curl/8.4.0")).isTrue();
        assertThat(ViewDeduper.looksLikeBot(null)).isTrue();
        assertThat(ViewDeduper.looksLikeBot("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Safari/605.1.15")).isFalse();
    }

    @Test
    void windowsIncludeTodayAndCountBackInUtcDays() {
        assertThat(PopularWindow.TODAY.since(DAY)).isEqualTo(DAY);
        assertThat(PopularWindow.WEEK.since(DAY)).isEqualTo(DAY.minusDays(6));
        assertThat(PopularWindow.MONTH.since(DAY)).isEqualTo(DAY.minusDays(29));
        assertThat(PopularWindow.YEAR.since(DAY)).isEqualTo(DAY.minusDays(364));
        assertThat(PopularWindow.ALL.since(DAY)).isNull();
        assertThat(PopularWindow.parse(null)).contains(PopularWindow.WEEK);
        assertThat(PopularWindow.parse(" Month ")).contains(PopularWindow.MONTH);
        assertThat(PopularWindow.parse("decade")).isEmpty();
    }
}
