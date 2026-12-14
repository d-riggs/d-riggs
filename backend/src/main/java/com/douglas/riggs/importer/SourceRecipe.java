package com.douglas.riggs.importer;

import java.time.Instant;
import java.util.List;

/**
 * A recipe in the shape every {@link RecipeSource} produces. The source adapter does
 * all source-specific work (field names, label vocabularies); the shared import
 * pipeline only ever sees this.
 *
 * @param sourceId             the recipe's id in the source system (makes imports re-runnable)
 * @param sourceUrl            attribution link to the source's own page for this recipe
 * @param originalUrl          the recipe's original website, if the source gives one
 * @param imageCreativeCommons {@code null} when unknown; never assumed to be licensed
 * @param lookups              cuisine / protein / diet values, already mapped to our vocabulary
 * @param tags                 free-form tags
 * @param warnings             problems found while mapping (unmapped labels etc.), for the report
 */
public record SourceRecipe(
        String sourceId,
        String title,
        String instructions,
        String imageUrl,
        String sourceUrl,
        String originalUrl,
        String imageSourceUrl,
        Boolean imageCreativeCommons,
        String videoUrl,
        Instant modifiedAt,
        List<LookupRef> lookups,
        List<String> tags,
        List<Ingredient> ingredients,
        List<String> warnings) {

    /** A value in one of our lookup categories, e.g. {@code cuisine / mediterranean}. */
    public record LookupRef(String category, String code) {
    }

    /** An ingredient line exactly as the source wrote it. */
    public record Ingredient(String name, String measure) {
    }
}
