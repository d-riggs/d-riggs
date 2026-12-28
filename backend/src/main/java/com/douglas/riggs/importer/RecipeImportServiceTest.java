package com.douglas.riggs.importer;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.douglas.riggs.importer.SourceRecipe.Ingredient;
import com.douglas.riggs.importer.SourceRecipe.LookupRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Runs the real import pipeline against a real PostgreSQL 17 (the same image as docker-compose),
 * with the real Flyway migrations. Needs Docker running.
 */
@SpringBootTest
@Testcontainers
class RecipeImportServiceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @Autowired
    RecipeImportService service;
    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void cleanImportedData() {
        // Lookup vocabularies come from the migrations and stay.
        jdbc.sql("truncate recipes, ingredients, tags restart identity cascade").update();
    }

    // ---- helpers --------------------------------------------------------------------

    private static RecipeSource sourceOf(SourceRecipe... recipes) {
        return new RecipeSource() {
            public String code() {
                return "fake";
            }

            public String recipeSourceType() {
                return "THEMEALDB"; // must pass recipes.source's CHECK constraint
            }

            public Batch fetch() {
                return new Batch(List.of(recipes), List.of());
            }
        };
    }

    private static SourceRecipe recipe(String id, String title, List<LookupRef> lookups, List<String> tags,
            Ingredient... ingredients) {
        return new SourceRecipe(id, title, "Cook it.", "https://example.test/" + id + ".jpg",
                "https://www.themealdb.com/meal/" + id, null, null, null, null, null,
                lookups, tags, List.of(ingredients), List.of());
    }

    private static final List<LookupRef> MOROCCAN = List.of(new LookupRef("cuisine", "moroccan"),
            new LookupRef("cuisine", "mediterranean"), new LookupRef("cuisine", "african"),
            new LookupRef("protein", "chicken"));

    private long count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }

    private List<String> lookupCodes(String sourceId, String category) {
        return jdbc.sql("""
                select v.code from recipe_values rv
                join lookup_values v on v.id = rv.value_id
                join lookup_categories c on c.id = v.category_id
                where rv.recipe_id = (select id from recipes where source_id = :sid) and c.code = :cat
                order by v.code
                """).param("sid", sourceId).param("cat", category).query(String.class).list();
    }

    // ---- tests ----------------------------------------------------------------------

    @Test
    void importsARecipeWithAllItsParts() {
        var source = sourceOf(recipe("1", "Moroccan Chicken Tagine", MOROCCAN, List.of("Stew", "Meat"),
                new Ingredient("Chicken Breast", "2 lbs"),
                new Ingredient("Flour", "1 1/2 cups"),
                new Ingredient("Salt", "Pinch"),
                new Ingredient("Black Pepper", "To taste"),
                new Ingredient("free-range egg, beaten", "1")));

        ImportReport report = service.run(source);

        assertThat(report.inserted).isEqualTo(1);
        assertThat(report.failed()).isZero();
        assertThat(lookupCodes("1", "cuisine")).containsExactly("african", "mediterranean", "moroccan");
        assertThat(lookupCodes("1", "protein")).containsExactly("chicken");

        Map<String, Object> row = jdbc.sql("select * from recipes where source_id = '1'").query().singleRow();
        assertThat(row).containsEntry("slug", "moroccan-chicken-tagine")
                .containsEntry("source", "THEMEALDB")
                .containsEntry("visibility", "PUBLIC")
                .containsEntry("source_url", "https://www.themealdb.com/meal/1");
        assertThat(row.get("image_creative_commons")).as("unknown stays unknown").isNull();

        record Line(int position, String name, BigDecimal quantity, String unit, String measure, String note) {
        }
        List<Line> lines = jdbc.sql("""
                select ri.position, i.name, ri.quantity, ri.unit, ri.measure_text, ri.note
                from recipe_ingredients ri join ingredients i on i.id = ri.ingredient_id
                where ri.recipe_id = (select id from recipes where source_id = '1') order by ri.position
                """).query((rs, n) -> new Line(rs.getInt(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4),
                rs.getString(5), rs.getString(6))).list();
        assertThat(lines).hasSize(5);
        assertThat(lines.get(0)).extracting(Line::name, Line::unit).containsExactly("Chicken Breast", "lb");
        assertThat(lines.get(0).quantity()).isEqualByComparingTo("2");
        assertThat(lines.get(1).quantity()).isEqualByComparingTo("1.5");
        assertThat(lines.get(1).unit()).isEqualTo("cup");
        assertThat(lines.get(2)).extracting(Line::quantity, Line::unit).containsExactly(new BigDecimal("1.000"), "pinch");
        assertThat(lines.get(3).quantity()).isNull();
        assertThat(lines.get(3).measure()).as("original text is always kept").isEqualTo("To taste");
        assertThat(lines.get(4)).extracting(Line::name, Line::note).containsExactly("Free-range egg", "beaten");

        assertThat(jdbc.sql("select distinct status from ingredients").query(String.class).list()).containsExactly("APPROVED");
        assertThat(jdbc.sql("select contains_gluten from ingredients where name = 'Flour'").query(Boolean.class).optional())
                .as("gluten data stays unknown (NULL) instead of being guessed").isEmpty();
        assertThat(jdbc.sql("select code from tags order by code").query(String.class).list()).containsExactly("meat", "stew");
        assertThat(report.unparsedMeasures).containsKey("to taste");
    }

    @Test
    void runningTheSameImportAgainChangesNothing() {
        var source = sourceOf(
                recipe("1", "Tagine", MOROCCAN, List.of("Stew"), new Ingredient("Chicken", "1 lb"), new Ingredient("Salt", "Pinch")),
                recipe("2", "Soup", List.of(new LookupRef("cuisine", "french")), List.of(), new Ingredient("Water", "1 litre")));

        service.run(source);
        long recipes = count("recipes"), lines = count("recipe_ingredients"), ingredients = count("ingredients"),
                tags = count("tags"), values = count("recipe_values");
        String slug = jdbc.sql("select slug from recipes where source_id = '1'").query(String.class).single();

        ImportReport second = service.run(source);

        assertThat(second.inserted).isZero();
        assertThat(second.updated).isEqualTo(2);
        assertThat(second.ingredientsCreated).isZero();
        assertThat(count("recipes")).isEqualTo(recipes);
        assertThat(count("recipe_ingredients")).isEqualTo(lines);
        assertThat(count("ingredients")).isEqualTo(ingredients);
        assertThat(count("tags")).isEqualTo(tags);
        assertThat(count("recipe_values")).isEqualTo(values);
        assertThat(jdbc.sql("select slug from recipes where source_id = '1'").query(String.class).single())
                .as("slugs, and so recipe URLs, stay stable").isEqualTo(slug);
    }

    @Test
    void singularAndPluralNamesShareOneIngredient() {
        ImportReport report = service.run(sourceOf(
                recipe("1", "A", List.of(), List.of(), new Ingredient("Chicken Breast", "1 lb"), new Ingredient("Eggs", "2")),
                recipe("2", "B", List.of(), List.of(), new Ingredient("Chicken Breasts", "2 lbs"), new Ingredient("Egg", "1"))));

        assertThat(count("ingredients")).isEqualTo(2);
        assertThat(report.mergedIngredients).containsEntry("Chicken Breasts", "Chicken Breast").containsEntry("Egg", "Eggs");
        assertThat(jdbc.sql("select count(distinct ingredient_id) from recipe_ingredients").query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void recipesWithTheSameTitleGetDifferentSlugs() {
        service.run(sourceOf(
                recipe("1", "Chicken Soup", List.of(), List.of()),
                recipe("2", "Chicken Soup", List.of(), List.of()),
                recipe("3", "Chicken Soup!", List.of(), List.of())));

        assertThat(jdbc.sql("select slug from recipes order by source_id").query(String.class).list())
                .containsExactly("chicken-soup", "chicken-soup-2", "chicken-soup-3");
    }

    @Test
    void oneBadRecipeDoesNotStopTheOthersAndLeavesNothingBehind() {
        String tooLong = "x".repeat(300); // ingredient names are limited to 200 characters by the schema
        ImportReport report = service.run(sourceOf(
                recipe("1", "Good one", List.of(), List.of(), new Ingredient("Flour", "1 cup")),
                recipe("2", "Bad one", List.of(), List.of("Orphan"), new Ingredient("Sugar", "1 cup"), new Ingredient(tooLong, "1")),
                recipe("3", "Good two", List.of(), List.of(), new Ingredient("Rice", "1 cup"))));

        assertThat(report.inserted).isEqualTo(2);
        assertThat(report.failed()).isEqualTo(1);
        assertThat(report.failures.get(0)).contains("Bad one");
        assertThat(jdbc.sql("select title from recipes order by title").query(String.class).list())
                .containsExactly("Good one", "Good two");
        assertThat(jdbc.sql("select count(*) from ingredients where name = 'Sugar'").query(Long.class).single())
                .as("the failed recipe's partial work was rolled back").isZero();
        assertThat(jdbc.sql("select count(*) from tags where code = 'orphan'").query(Long.class).single()).isZero();
    }

    @Test
    void reimportReplacesIngredientsButKeepsAllergenAndDietLinksAddedElsewhere() {
        service.run(sourceOf(recipe("1", "Tagine", MOROCCAN, List.of("Stew"),
                new Ingredient("Chicken", "1 lb"), new Ingredient("Almonds", "1 cup"))));

        // something outside the importer (later: allergen derivation) marks the recipe as containing tree nuts
        jdbc.sql("""
                insert into recipe_values (recipe_id, value_id)
                select r.id, v.id from recipes r, lookup_values v join lookup_categories c on c.id = v.category_id
                where r.source_id = '1' and c.code = 'allergen' and v.code = 'tree-nuts'
                """).update();

        service.run(sourceOf(recipe("1", "Tagine", List.of(new LookupRef("cuisine", "moroccan")), List.of("Spicy"),
                new Ingredient("Chicken", "2 lb"))));

        assertThat(jdbc.sql("select count(*) from recipe_ingredients").query(Long.class).single()).isEqualTo(1);
        assertThat(lookupCodes("1", "cuisine")).as("cuisines are replaced").containsExactly("moroccan");
        assertThat(lookupCodes("1", "protein")).as("protein is replaced (now none)").isEmpty();
        assertThat(lookupCodes("1", "allergen")).as("links the importer does not own survive").containsExactly("tree-nuts");
        assertThat(jdbc.sql("select t.code from recipe_tags rt join tags t on t.id = rt.tag_id").query(String.class).list())
                .containsExactly("spicy");
    }

    @Test
    void aLookupValueThatDoesNotExistIsReportedNotFatal() {
        ImportReport report = service.run(sourceOf(
                recipe("1", "Odd", List.of(new LookupRef("cuisine", "atlantean"), new LookupRef("cuisine", "french")), List.of())));

        assertThat(report.failed()).isZero();
        assertThat(lookupCodes("1", "cuisine")).containsExactly("french");
        assertThat(report.unmappedLabels).containsKey("lookup value missing: cuisine/atlantean");
    }

    @Test
    void everyCodeInTheMappingFilesExistsInTheDatabase() throws Exception {
        // guards against a typo in countries.map / categories.map, or a seed value that is missing
        List<String> known = jdbc.sql("select c.code || '/' || v.code from lookup_values v join lookup_categories c on c.id = v.category_id")
                .query(String.class).list();
        List<String> missing = new java.util.ArrayList<>();

        for (String line : resourceLines("import/themealdb/countries.map")) {
            for (String code : line.substring(line.indexOf('=') + 1).split(",")) {
                if (!code.isBlank() && !known.contains("cuisine/" + code.trim())) {
                    missing.add("countries.map: cuisine/" + code.trim());
                }
            }
        }
        for (String line : resourceLines("import/themealdb/categories.map")) {
            for (String target : line.substring(line.indexOf('=') + 1).split(",")) {
                String t = target.trim();
                if (!t.isEmpty() && !t.startsWith("tag:") && !known.contains(t.replace(':', '/'))) {
                    missing.add("categories.map: " + t);
                }
            }
        }
        assertThat(missing).isEmpty();
    }

    private static List<String> resourceLines(String path) throws java.io.IOException {
        try (var in = RecipeImportServiceTest.class.getClassLoader().getResourceAsStream(path)) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
                    .map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
        }
    }
}
