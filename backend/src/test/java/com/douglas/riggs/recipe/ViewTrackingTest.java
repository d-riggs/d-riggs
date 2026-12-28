package com.douglas.riggs.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers
class ViewTrackingTest {

    private static final String BROWSER = "Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Safari/605.1.15";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @Autowired
    RecipeService service;
    @Autowired
    ViewTracker tracker;
    @Autowired
    RecipeController api;
    @Autowired
    JdbcClient jdbc;

    private static final java.util.concurrent.atomic.AtomicInteger NEXT = new java.util.concurrent.atomic.AtomicInteger();

    /** A client address never used before: the deduper outlives a test and recipe ids restart at 1. */
    private static String fresh() {
        return "10.0." + (NEXT.incrementAndGet() / 250) + "." + (NEXT.get() % 250);
    }

    @BeforeEach
    void reset() {
        tracker.flush(); // nothing left over from another test
        jdbc.sql("truncate recipes, ingredients, tags restart identity cascade").update();
    }

    private void recipe(String slug, String source, String visibility) {
        jdbc.sql("""
                insert into recipes (title, slug, instructions, source, source_id, visibility)
                values (:s, :s, 'Cook.', :src, :s, :vis)
                """).param("s", slug).param("src", source).param("vis", visibility).update();
    }

    private void views(String slug, int daysAgo, int n) {
        jdbc.sql("""
                insert into recipe_daily_views (recipe_id, day, views)
                values ((select id from recipes where slug = :s), :day, :n)
                """).param("s", slug).param("day", LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo)).param("n", n).update();
        jdbc.sql("update recipes set view_count = view_count + :n where slug = :s").param("s", slug).param("n", n).update();
    }

    private List<String> popular(String window) {
        return api.popular(window, null).stream().map(RecipeSummary::slug).toList();
    }

    @Test
    void viewsAreBufferedThenFlushedToBothTables() {
        recipe("soup", "THEMEALDB", "PUBLIC");

        assertThat(service.recordView("soup", fresh(), BROWSER)).isTrue();
        assertThat(service.recordView("soup", fresh(), BROWSER)).isTrue();
        assertThat(jdbc.sql("select view_count from recipes").query(Long.class).single()).as("nothing written yet").isZero();

        assertThat(tracker.flush()).isEqualTo(1);

        assertThat(jdbc.sql("select view_count from recipes").query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("select views from recipe_daily_views").query(Integer.class).single()).isEqualTo(2);

        // a later flush adds to the same day row instead of replacing it
        service.recordView("soup", fresh(), BROWSER);
        tracker.flush();
        assertThat(jdbc.sql("select views from recipe_daily_views").query(Integer.class).single()).isEqualTo(3);
        assertThat(jdbc.sql("select view_count from recipes").query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void botsRepeatsAndUnknownOrPrivateRecipesDoNotCount() {
        recipe("soup", "THEMEALDB", "PUBLIC");
        recipe("secret", "USER", "PRIVATE");

        String me = fresh();
        service.recordView("soup", me, BROWSER);
        service.recordView("soup", me, BROWSER);                  // repeat
        service.recordView("soup", fresh(), "Googlebot/2.1");     // bot
        assertThat(service.recordView("secret", me, BROWSER)).as("private looks like missing").isFalse();
        assertThat(service.recordView("nope", me, BROWSER)).isFalse();
        assertThat(service.recordView("Bad Slug!", me, BROWSER)).isFalse();
        tracker.flush();

        assertThat(jdbc.sql("select view_count from recipes where slug = 'soup'").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("select view_count from recipes where slug = 'secret'").query(Long.class).single()).isZero();
    }

    @Test
    void popularListsRankByWindow() {
        for (String s : List.of("old-favourite", "steady", "hot-today", "unseen")) {
            recipe(s, "THEMEALDB", "PUBLIC");
        }
        views("old-favourite", 200, 1000);  // huge, but only inside the year / all-time windows
        views("steady", 3, 10);
        views("steady", 20, 10);
        views("hot-today", 0, 5);

        assertThat(popular("today")).containsExactly("hot-today");
        assertThat(popular("week")).containsExactly("steady", "hot-today");   // 10 vs 5
        assertThat(popular(null)).as("default is week").containsExactly("steady", "hot-today");
        assertThat(popular("month")).containsExactly("steady", "hot-today");  // steady 20 vs 5
        assertThat(popular("year")).containsExactly("old-favourite", "steady", "hot-today");
        assertThat(popular("all")).containsExactly("old-favourite", "steady", "hot-today");
        assertThat(popular("all")).doesNotContain("unseen");
    }

    @Test
    void popularListsLeaveOutAiGeneratedAndPrivateRecipes() {
        recipe("real", "THEMEALDB", "PUBLIC");
        recipe("ai-demo", "AI_GENERATED", "PUBLIC");
        recipe("secret", "USER", "PRIVATE");
        for (String s : List.of("real", "ai-demo", "secret")) {
            views(s, 0, s.equals("real") ? 1 : 100);
        }

        assertThat(popular("today")).containsExactly("real");
        assertThat(popular("all")).containsExactly("real");
    }

    @Test
    void popularRespectsLimitAndRejectsBadInput() {
        for (int i = 1; i <= 5; i++) {
            recipe("r" + i, "THEMEALDB", "PUBLIC");
            views("r" + i, 0, i);
        }
        assertThat(api.popular("week", 2).stream().map(RecipeSummary::slug)).containsExactly("r5", "r4");

        var e = org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class, () -> api.popular("decade", null));
        assertThat(e.getStatusCode().value()).isEqualTo(400);
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class, () -> api.popular("week", 0))
                .getStatusCode().value()).isEqualTo(400);
    }
}
