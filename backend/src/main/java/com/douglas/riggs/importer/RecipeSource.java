package com.douglas.riggs.importer;

import java.util.List;

/**
 * Something recipes can be imported from. Adding a source means writing one
 * implementation (and a mapping from its vocabulary to ours); the pipeline in
 * {@link RecipeImportService} is shared.
 */
public interface RecipeSource {

    /** Short name used on the command line, e.g. {@code themealdb}. */
    String code();

    /** The value stored in {@code recipes.source}, e.g. {@code THEMEALDB}. Must pass that column's CHECK. */
    String recipeSourceType();

    /** Fetches everything this source has. */
    Batch fetch();

    /** @param notes anything worth telling the person running the import (e.g. completeness checks) */
    record Batch(List<SourceRecipe> recipes, List<String> notes) {
    }
}
