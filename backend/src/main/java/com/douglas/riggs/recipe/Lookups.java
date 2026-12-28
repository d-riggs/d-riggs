package com.douglas.riggs.recipe;

import java.util.List;

/** The values the filter UI offers, each with how many public recipes use it. Only approved values appear. */
public record Lookups(
        List<Item> cuisines,
        List<Item> proteins,
        List<Item> diets,
        List<Item> allergens,
        List<Item> tags) {

    public record Item(String code, String name, long recipeCount) {
    }
}
