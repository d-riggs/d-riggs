package com.douglas.riggs.recipe;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Everything shown on a recipe page.
 *
 * <p><b>Allergens:</b> {@code allergens} lists what a recipe is known to contain. An empty list
 * means "nothing recorded", NOT "allergen-free": most recipes have not been assessed. The UI must
 * say so and must never present an empty list as a safety claim.
 */
public record RecipeDetail(
        String slug,
        String title,
        String description,
        String instructions,
        String imageUrl,
        String source,
        Integer servings,
        Integer prepMinutes,
        Integer cookMinutes,
        Instant createdAt,
        Instant updatedAt,
        List<Label> cuisines,
        List<Label> proteins,
        List<Label> diets,
        List<Label> allergens,
        List<Label> tags,
        List<IngredientLine> ingredients,
        /** The credit the source requires us to show, or null when none is required. */
        Attribution attribution,
        String originalUrl,
        String videoUrl,
        String imageSourceUrl,
        /** null = unknown. Never assumed to be licensed. */
        Boolean imageCreativeCommons,
        Instant sourceModifiedAt) {

    public record IngredientLine(int position, String name, String measureText, BigDecimal quantity, String unit, String note) {
    }

    /** @param text what to display; @param url where it links */
    public record Attribution(String text, String url) {
    }
}
