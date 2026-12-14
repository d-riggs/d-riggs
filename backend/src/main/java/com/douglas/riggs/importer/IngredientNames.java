package com.douglas.riggs.importer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Normalizes ingredient names so "Chicken Breast", "chicken breasts" and
 * "chicken breast, skinned" end up as one ingredient.
 */
public final class IngredientNames {

    /** @param name the ingredient proper; @param note preparation text that followed a comma, or null */
    public record Normalized(String name, String note) {
    }

    private IngredientNames() {
    }

    public static Normalized normalize(String raw) {
        String collapsed = raw.trim().replaceAll("\\s+", " ");
        String name = collapsed;
        String note = null;
        int comma = collapsed.indexOf(',');
        if (comma > 0) {
            name = collapsed.substring(0, comma).trim();
            String rest = collapsed.substring(comma + 1).trim();
            note = rest.isEmpty() ? null : rest.length() > 200 ? rest.substring(0, 200) : rest;
        }
        if (name.isEmpty()) {
            return new Normalized(collapsed, null);
        }
        if (name.equals(name.toLowerCase(Locale.ROOT))) {
            name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
        return new Normalized(name, note);
    }

    /**
     * Lower-case keys to look for when deciding whether an ingredient already exists,
     * most preferred first: the exact name, then singular forms, then plural forms.
     * Only forms that already exist are reused, so a wrong guess here cannot invent anything.
     */
    public static List<String> lookupKeys(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        Set<String> keys = new LinkedHashSet<>();
        keys.add(n);
        if (n.endsWith("ies") && n.length() > 4) {
            keys.add(n.substring(0, n.length() - 3) + "y");
        }
        if ((n.endsWith("ches") || n.endsWith("shes") || n.endsWith("xes") || n.endsWith("ses")
                || n.endsWith("oes")) && n.length() > 4) {
            keys.add(n.substring(0, n.length() - 2));
        }
        if (n.endsWith("s") && !n.endsWith("ss") && n.length() > 3) {
            keys.add(n.substring(0, n.length() - 1));
        }
        // plural forms of a singular name
        if (n.endsWith("y") && n.length() > 2) {
            keys.add(n.substring(0, n.length() - 1) + "ies");
        }
        if (n.endsWith("ch") || n.endsWith("sh") || n.endsWith("x") || n.endsWith("o")) {
            keys.add(n + "es");
        }
        keys.add(n + "s");
        return new ArrayList<>(keys);
    }
}
