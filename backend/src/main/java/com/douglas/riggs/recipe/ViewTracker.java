package com.douglas.riggs.recipe;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Records recipe views cheaply and writes them to the database in batches. */
@Service
class ViewTracker {

    private static final Logger log = LoggerFactory.getLogger(ViewTracker.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ViewBuffer buffer = new ViewBuffer();
    private final ViewDeduper deduper = new ViewDeduper(Duration.ofMinutes(30), 50_000);

    ViewTracker(JdbcClient jdbc, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /**
     * @return false if the recipe does not exist or is not public; true otherwise, even when the
     *         view was not counted (bot or repeat), because the caller need not know
     */
    boolean record(String slug, String client, String userAgent) {
        Optional<Long> id = jdbc.sql("select id from recipes where slug = :slug and visibility = 'PUBLIC'")
                .param("slug", slug).query(Long.class).optional();
        if (id.isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        if (!ViewDeduper.looksLikeBot(userAgent) && deduper.shouldCount(client, id.get(), now)) {
            buffer.add(id.get(), LocalDate.now(clock)); // UTC day, matching the popular-list windows
        }
        return true;
    }

    @Scheduled(fixedDelay = 10_000)
    void scheduledFlush() {
        flush();
    }

    @PreDestroy
    void flushOnShutdown() {
        flush();
    }

    /** Writes buffered counts: per (recipe, day) adds to recipe_daily_views and to recipes.view_count, in one transaction. */
    synchronized int flush() {
        Map<ViewBuffer.Key, Integer> batch = buffer.drain();
        if (batch.isEmpty()) {
            return 0;
        }
        try {
            tx.executeWithoutResult(status -> batch.forEach((key, n) -> {
                jdbc.sql("""
                        insert into recipe_daily_views (recipe_id, day, views) values (:id, :day, :n)
                        on conflict (recipe_id, day) do update set views = recipe_daily_views.views + excluded.views
                        """).param("id", key.recipeId()).param("day", key.day()).param("n", n).update();
                jdbc.sql("update recipes set view_count = view_count + :n where id = :id")
                        .param("id", key.recipeId()).param("n", n).update();
            }));
        } catch (RuntimeException e) {
            // the transaction rolled back: put the counts back so they are retried on the next flush
            batch.forEach(buffer::add);
            log.warn("View flush failed, will retry ({} recipe/day counts kept)", batch.size(), e);
            return 0;
        }
        return batch.size();
    }
}
