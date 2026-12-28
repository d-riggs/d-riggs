package com.douglas.riggs.recipe;

import java.util.List;

/** One page of recipes. Pass {@code nextCursor} back as {@code cursor} for the next page; null means no more. */
public record RecipePage(List<RecipeSummary> items, String nextCursor) {
}
