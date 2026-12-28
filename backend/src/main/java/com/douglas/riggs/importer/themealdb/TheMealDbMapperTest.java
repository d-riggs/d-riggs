package com.douglas.riggs.importer.themealdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.douglas.riggs.importer.SourceRecipe;
import com.douglas.riggs.importer.SourceRecipe.LookupRef;
import org.junit.jupiter.api.Test;

/** Uses invented recipes shaped like TheMealDB's responses, so no third-party content is stored in the repo. */
class TheMealDbMapperTest {

    private final TheMealDbMapper mapper = TheMealDbMapper.fromClasspath();

    /** The 63 countries seen in TheMealDB when this was written. Every one must have a mapping. */
    private static final List<String> COUNTRIES_SEEN = List.of(
            "Afghanistan", "Albania", "Algeria", "Andorra", "Angola", "Antigua and Barbuda", "Argentina", "Armenia",
            "Aruba", "Australia", "Austria", "Azerbaijan", "Bahamas", "Bangladesh", "Barbados", "Belgium", "Botswana",
            "Brazil", "Bulgaria", "Cambodia", "Canada", "Cayman Islands", "Chile", "China", "Colombia", "Costa Rica",
            "Croatia", "Cuba", "Denmark", "Dominica", "Egypt", "Estonia", "France", "Greece", "India", "Ireland",
            "Italy", "Jamaica", "Japan", "Kenya", "Laos", "Malaysia", "Mexico", "Morocco", "Netherlands", "Norway",
            "Philippines", "Poland", "Portugal", "Russia", "Saudi Arabia", "Slovakia", "Spain", "Syria", "Thailand",
            "Tunisia", "Turkey", "Ukraine", "United Kingdom", "United States", "Uruguay", "Venezuela", "Vietnam");

    private static final List<String> CATEGORIES_SEEN = List.of("Beef", "Breakfast", "Chicken", "Dessert", "Goat",
            "Lamb", "Miscellaneous", "Pasta", "Pork", "Seafood", "Side", "Starter", "Vegan", "Vegetarian");

    private static Map<String, String> meal() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("idMeal", "90001");
        m.put("strMeal", "  Test Tagine ");
        m.put("strCategory", "Chicken");
        m.put("strArea", null);
        m.put("strCountry", "Morocco");
        m.put("strInstructions", "step 1\r\nChop.\r\nstep 2\r\nCook.");
        m.put("strMealThumb", "https://example.test/img.jpg");
        m.put("strTags", "Meat, Stew,,");
        m.put("strYoutube", "");
        m.put("strSource", "https://example.test/original");
        m.put("strImageSource", null);
        m.put("strCreativeCommonsConfirmed", null);
        m.put("dateModified", "2026-06-28 21:24:02");
        for (int i = 1; i <= 20; i++) {
            m.put("strIngredient" + i, "");
            m.put("strMeasure" + i, "");
        }
        m.put("strIngredient1", "Chicken Breast");
        m.put("strMeasure1", "2 lbs");
        m.put("strIngredient2", "Salt");
        m.put("strMeasure2", "Pinch");
        return m;
    }

    @Test
    void mapsTheFields() {
        SourceRecipe r = mapper.map(meal());

        assertThat(r.sourceId()).isEqualTo("90001");
        assertThat(r.title()).isEqualTo("Test Tagine");
        assertThat(r.instructions()).isEqualTo("step 1\nChop.\nstep 2\nCook.");
        assertThat(r.imageUrl()).isEqualTo("https://example.test/img.jpg");
        assertThat(r.sourceUrl()).isEqualTo("https://www.themealdb.com/meal/90001");
        assertThat(r.originalUrl()).isEqualTo("https://example.test/original");
        assertThat(r.videoUrl()).isNull();
        assertThat(r.imageSourceUrl()).isNull();
        assertThat(r.imageCreativeCommons()).isNull();
        assertThat(r.modifiedAt()).isEqualTo(Instant.parse("2026-06-28T21:24:02Z"));
        assertThat(r.ingredients()).containsExactly(
                new SourceRecipe.Ingredient("Chicken Breast", "2 lbs"),
                new SourceRecipe.Ingredient("Salt", "Pinch"));
        assertThat(r.tags()).containsExactly("Meat", "Stew");
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    void moroccoIsMoroccanMediterraneanAndAfrican_chickenIsTheProtein() {
        SourceRecipe r = mapper.map(meal());
        assertThat(r.lookups()).containsExactlyInAnyOrder(
                new LookupRef("cuisine", "moroccan"),
                new LookupRef("cuisine", "mediterranean"),
                new LookupRef("cuisine", "african"),
                new LookupRef("protein", "chicken"));
    }

    @Test
    void usesTheAreaOnlyWhenThereIsNoCountry() {
        Map<String, String> m = meal();
        m.put("strCountry", null);
        m.put("strArea", "Italy");
        assertThat(mapper.map(m).lookups()).contains(new LookupRef("cuisine", "italian"));
    }

    @Test
    void veganIsAlsoVegetarian_dessertBecomesATag() {
        Map<String, String> vegan = meal();
        vegan.put("strCategory", "Vegan");
        assertThat(mapper.map(vegan).lookups()).contains(new LookupRef("diet", "vegan"), new LookupRef("diet", "vegetarian"));

        Map<String, String> dessert = meal();
        dessert.put("strCategory", "Dessert");
        SourceRecipe r = mapper.map(dessert);
        assertThat(r.tags()).contains("dessert");
        assertThat(r.lookups()).noneMatch(l -> l.category().equals("protein"));
    }

    @Test
    void unknownCountryAndCategoryProduceWarningsInsteadOfFailing() {
        Map<String, String> m = meal();
        m.put("strCountry", "Atlantis");
        m.put("strCategory", "Gruel");
        SourceRecipe r = mapper.map(m);
        assertThat(r.warnings()).containsExactly("country with no mapping: Atlantis", "category with no mapping: Gruel");
        assertThat(r.lookups()).isEmpty();
    }

    @Test
    void creativeCommonsStaysUnknownUnlessStated() {
        assertThat(TheMealDbMapper.parseBoolean(null)).isNull();
        assertThat(TheMealDbMapper.parseBoolean("")).isNull();
        assertThat(TheMealDbMapper.parseBoolean("maybe")).isNull();
        assertThat(TheMealDbMapper.parseBoolean("Yes")).isTrue();
        assertThat(TheMealDbMapper.parseBoolean("no")).isFalse();
    }

    @Test
    void badDateBecomesNullNotAnError() {
        assertThat(TheMealDbMapper.parseModified("not a date")).isNull();
        assertThat(TheMealDbMapper.parseModified("")).isNull();
    }

    @Test
    void everyCountryAndCategorySeenInTheDataIsMapped() {
        for (String country : COUNTRIES_SEEN) {
            Map<String, String> m = meal();
            m.put("strCountry", country);
            assertThat(mapper.map(m).warnings()).as(country).isEmpty();
        }
        for (String category : CATEGORIES_SEEN) {
            Map<String, String> m = meal();
            m.put("strCategory", category);
            assertThat(mapper.map(m).warnings()).as(category).isEmpty();
        }
    }
}
