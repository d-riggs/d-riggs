package com.douglas.riggs.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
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

/** Exercises the controller's logic (service + SQL) against a real PostgreSQL with the real migrations. */
@SpringBootTest
@Testcontainers
class RecipeApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @Autowired
    RecipeController api;
    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void reset() {
        jdbc.sql("truncate recipes, ingredients, tags restart identity cascade").update();
        jdbc.sql("update lookup_values set status = 'APPROVED'").update(); // a test may demote a value
    }

    /** Inserts a recipe; created_at is spaced one minute apart by id so ordering is deterministic. */
    private void recipe(int n, String source, String visibility, String... valueCodes) {
        jdbc.sql("""
                insert into recipes (title, slug, instructions, source, source_id, source_url, visibility, created_at)
                values (:t, :s, 'Cook.', :src, :sid, 'https://www.themealdb.com/meal/' || :sid, :vis,
                        now() - make_interval(mins => 100 - :n))
                """).param("t", "Recipe " + n).param("s", "recipe-" + n).param("src", source)
                .param("sid", "id" + n).param("vis", visibility).param("n", n).update();
        for (String code : valueCodes) {
            jdbc.sql("""
                    insert into recipe_values (recipe_id, value_id)
                    select (select id from recipes where slug = :s), id from lookup_values where code = :c
                    """).param("s", "recipe-" + n).param("c", code).update();
        }
    }

    private RecipePage list(List<String> cuisine, List<String> diet, String cursor, Integer limit) {
        return api.list(cuisine, null, diet, null, cursor, limit);
    }

    private static List<String> slugs(RecipePage p) {
        return p.items().stream().map(RecipeSummary::slug).toList();
    }

    @Test
    void newestFirstAndPagesNeitherRepeatNorSkip() {
        for (int i = 1; i <= 7; i++) {
            recipe(i, "THEMEALDB", "PUBLIC", "italian");
        }
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            RecipePage page = list(null, null, cursor, 3);
            seen.addAll(slugs(page));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).containsExactly("recipe-7", "recipe-6", "recipe-5", "recipe-4", "recipe-3", "recipe-2", "recipe-1");
    }

    @Test
    void lastPageHasNoCursorWhenExactlyFull() {
        for (int i = 1; i <= 3; i++) {
            recipe(i, "THEMEALDB", "PUBLIC");
        }
        assertThat(list(null, null, null, 3).nextCursor()).isNull();
    }

    @Test
    void privateRecipesNeverAppearInListsDetailOrCounts() {
        recipe(1, "THEMEALDB", "PUBLIC", "italian");
        recipe(2, "USER", "PRIVATE", "italian");

        assertThat(slugs(list(null, null, null, null))).containsExactly("recipe-1");
        assertThat(api.detail("recipe-1")).isNotNull();
        org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class, () -> api.detail("recipe-2"));
        var italian = api.lookups().getBody().cuisines().stream().filter(i -> i.code().equals("italian")).findFirst().orElseThrow();
        assertThat(italian.recipeCount()).isEqualTo(1);
    }

    @Test
    void cuisineFilterMatchesAnyAndDietFilterRequiresAll() {
        recipe(1, "THEMEALDB", "PUBLIC", "italian", "vegan", "gluten-free");
        recipe(2, "THEMEALDB", "PUBLIC", "greek", "vegan");
        recipe(3, "THEMEALDB", "PUBLIC", "french", "vegan", "gluten-free");

        assertThat(slugs(list(List.of("italian", "greek"), null, null, null))).containsExactly("recipe-2", "recipe-1");
        assertThat(slugs(list(null, List.of("vegan"), null, null))).hasSize(3);
        assertThat(slugs(list(null, List.of("vegan", "gluten-free"), null, null))).containsExactly("recipe-3", "recipe-1");
        assertThat(slugs(list(List.of("Italian"), List.of("vegan", "gluten-free"), null, null)))
                .as("codes are case-insensitive and filters combine with AND").containsExactly("recipe-1");
    }

    @Test
    void detailShowsAttributionAndNeverClaimsAllergenFree() {
        recipe(1, "THEMEALDB", "PUBLIC", "italian", "tree-nuts");
        recipe(2, "AI_GENERATED", "PUBLIC");

        RecipeDetail d = api.detail("recipe-1");
        assertThat(d.attribution().text()).contains("TheMealDB");
        assertThat(d.attribution().url()).isEqualTo("https://www.themealdb.com/meal/id1");
        assertThat(d.allergens()).extracting(Label::code).containsExactly("tree-nuts");
        assertThat(d.cuisines()).extracting(Label::code).containsExactly("italian");
        assertThat(d.imageCreativeCommons()).isNull();

        RecipeDetail ai = api.detail("recipe-2");
        assertThat(ai.source()).isEqualTo("AI_GENERATED");
        assertThat(ai.attribution()).isNull();
    }

    @Test
    void badInputIsAClientError() {
        for (Runnable bad : List.<Runnable>of(
                () -> list(null, null, "not-a-cursor", null),
                () -> list(List.of("x'; drop table recipes;--"), null, null, null),
                () -> list(null, null, null, 0),
                () -> list(java.util.stream.IntStream.range(0, 11).mapToObj(i -> "c" + i).toList(), null, null, null))) {
            var e = org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class, bad::run);
            assertThat(e.getStatusCode().value()).isEqualTo(400);
        }
        var notFound = org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class, () -> api.detail("Bad Slug!"));
        assertThat(notFound.getStatusCode().value()).isEqualTo(404);
        assertThat(jdbc.sql("select count(*) from recipes").query(Long.class).single()).isZero(); // and nothing was dropped
    }

    @Test
    void oversizedLimitIsCapped() {
        for (int i = 1; i <= 60; i++) {
            recipe(i, "THEMEALDB", "PUBLIC");
        }
        assertThat(list(null, null, null, 500).items()).hasSize(RecipeService.MAX_LIMIT);
    }

    @Test
    void lookupsListOnlyApprovedValues() {
        jdbc.sql("update lookup_values set status = 'PENDING' where code = 'italian'").update();
        var lookups = api.lookups().getBody();
        assertThat(lookups.cuisines()).extracting(Lookups.Item::code).doesNotContain("italian").contains("french");
        assertThat(lookups.diets()).extracting(Lookups.Item::code).contains("vegan");
    }
}
