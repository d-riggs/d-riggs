package com.douglas.riggs.recipe;

import java.util.List;

/**
 * Which recipes to list. Different filters combine with AND. Within one filter,
 * cuisines / proteins / tags match ANY of the given codes, while diets must ALL match
 * (asking for vegan and gluten-free narrows the list).
 */
record RecipeFilter(List<String> cuisines, List<String> proteins, List<String> diets, List<String> tags) {
}
