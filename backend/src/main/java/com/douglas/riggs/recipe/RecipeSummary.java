package com.douglas.riggs.recipe;

import java.time.Instant;
import java.util.List;

/** What a recipe list shows for each recipe. */
public record RecipeSummary(
        String slug,
        String title,
        String imageUrl,
        /** USER, THEMEALDB or AI_GENERATED. The UI uses this for the "AI-generated" badge. */
        String source,
        Integer servings,
        Integer prepMinutes,
        Integer cookMinutes,
        Instant createdAt,
        List<Label> cuisines,
        List<Label> proteins,
        List<Label> diets,
        List<Label> tags) {
}
