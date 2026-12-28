package com.douglas.riggs.recipe;

/**
 * The credit a recipe's source requires us to display. TheMealDB's terms require us to mention
 * them as the source and link back (see docs/PLAN.md section 4a), so the API always supplies the
 * text and link, and the UI only has to show it.
 */
final class Attributions {

    private static final String THEMEALDB_HOME = "https://www.themealdb.com/";

    private Attributions() {
    }

    static RecipeDetail.Attribution forSource(String source, String sourceUrl) {
        if ("THEMEALDB".equals(source)) {
            return new RecipeDetail.Attribution("Recipe data and imagery: TheMealDB",
                    sourceUrl != null ? sourceUrl : THEMEALDB_HOME);
        }
        return null;
    }
}
