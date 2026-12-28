package com.douglas.riggs.importer.themealdb;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.douglas.riggs.importer.SourceRecipe;
import com.douglas.riggs.importer.SourceRecipe.LookupRef;

/**
 * Converts one raw TheMealDB meal (field name to value) into a {@link SourceRecipe}.
 * Pure and offline, so it is easy to test.
 */
public final class TheMealDbMapper {

    static final String MEAL_PAGE = "https://www.themealdb.com/meal/";
    private static final DateTimeFormatter MODIFIED = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_INGREDIENT_SLOTS = 30; // the API currently has 20; leave room

    private final Map<String, List<String>> countryCuisines;
    private final Map<String, List<String>> categoryTargets;

    public TheMealDbMapper(Map<String, List<String>> countryCuisines, Map<String, List<String>> categoryTargets) {
        this.countryCuisines = countryCuisines;
        this.categoryTargets = categoryTargets;
    }

    public static TheMealDbMapper fromClasspath() {
        return new TheMealDbMapper(
                MappingFile.read("import/themealdb/countries.map"),
                MappingFile.read("import/themealdb/categories.map"));
    }

    public SourceRecipe map(Map<String, String> raw) {
        List<String> warnings = new ArrayList<>();
        List<LookupRef> lookups = new ArrayList<>();
        Set<String> tags = new LinkedHashSet<>();

        // Cuisine: strCountry is always filled in and consistent; strArea is patchy, so only a fallback.
        String country = firstNonBlank(raw.get("strCountry"), raw.get("strArea"));
        if (country != null) {
            List<String> cuisines = countryCuisines.get(country.toLowerCase(Locale.ROOT));
            if (cuisines == null) {
                warnings.add("country with no mapping: " + country);
            } else {
                cuisines.forEach(code -> lookups.add(new LookupRef("cuisine", code)));
            }
        }

        String category = blankToNull(raw.get("strCategory"));
        if (category != null) {
            List<String> targets = categoryTargets.get(category.toLowerCase(Locale.ROOT));
            if (targets == null) {
                warnings.add("category with no mapping: " + category);
            } else {
                for (String target : targets) {
                    int colon = target.indexOf(':');
                    String kind = target.substring(0, colon);
                    String code = target.substring(colon + 1);
                    if (kind.equals("tag")) {
                        tags.add(code);
                    } else {
                        lookups.add(new LookupRef(kind, code));
                    }
                }
            }
        }

        String rawTags = raw.get("strTags");
        if (rawTags != null) {
            for (String tag : rawTags.split(",")) {
                if (!tag.isBlank()) {
                    tags.add(tag.trim());
                }
            }
        }

        List<SourceRecipe.Ingredient> ingredients = new ArrayList<>();
        for (int i = 1; i <= MAX_INGREDIENT_SLOTS; i++) {
            String name = blankToNull(raw.get("strIngredient" + i));
            if (name != null) {
                ingredients.add(new SourceRecipe.Ingredient(name, blankToNull(raw.get("strMeasure" + i))));
            }
        }

        String id = raw.get("idMeal");
        String instructions = raw.get("strInstructions");
        return new SourceRecipe(
                id,
                raw.get("strMeal").trim(),
                instructions == null ? "" : instructions.replace("\r\n", "\n").replace('\r', '\n').trim(),
                blankToNull(raw.get("strMealThumb")),
                MEAL_PAGE + id,
                blankToNull(raw.get("strSource")),
                blankToNull(raw.get("strImageSource")),
                parseBoolean(raw.get("strCreativeCommonsConfirmed")),
                blankToNull(raw.get("strYoutube")),
                parseModified(raw.get("dateModified")),
                List.copyOf(lookups),
                List.copyOf(tags),
                List.copyOf(ingredients),
                List.copyOf(warnings));
    }

    static Boolean parseBoolean(String s) {
        if (s == null) {
            return null;
        }
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "yes", "true", "1" -> Boolean.TRUE;
            case "no", "false", "0" -> Boolean.FALSE;
            default -> null; // unknown stays unknown
        };
    }

    static Instant parseModified(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.trim(), MODIFIED).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String firstNonBlank(String a, String b) {
        String x = blankToNull(a);
        return x != null ? x : blankToNull(b);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
