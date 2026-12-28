package com.douglas.riggs.recipe;

/** A lookup value or tag as the API shows it: a stable {@code code} for filtering and a display {@code name}. */
public record Label(String code, String name) {
}
