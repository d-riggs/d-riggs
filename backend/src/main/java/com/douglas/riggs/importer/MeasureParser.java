package com.douglas.riggs.importer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a free-text measure like {@code "1 1/2 cups"} into a quantity and a canonical
 * unit, so nutrition can later be computed from it. The original text is always kept
 * separately, so anything we cannot parse loses nothing.
 */
public final class MeasureParser {

    /** Quantity and unit; either may be null when the text does not say. */
    public record Parsed(BigDecimal quantity, String unit) {
        static final Parsed NONE = new Parsed(null, null);
    }

    private static final Map<Character, Double> UNICODE_FRACTIONS = Map.of(
            '½', 0.5, '¼', 0.25, '¾', 0.75, '⅓', 1.0 / 3, '⅔', 2.0 / 3, '⅛', 0.125);

    /** "1 1/2", "1/2", "1.5", "2", "1½", "½", optionally a range "2-3". */
    private static final Pattern NUMBER = Pattern.compile(
            "^(\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?\\s*[½¼¾⅓⅔⅛]?|[½¼¾⅓⅔⅛])"
                    + "(?:\\s*[-–]\\s*(\\d+(?:\\.\\d+)?))?");

    private static final Pattern FIRST_WORD = Pattern.compile("^\\s*([\\p{L}]+)");

    /** Spellings seen in the data mapped to one canonical unit. */
    private static final Map<String, String> UNITS = Map.ofEntries(
            Map.entry("g", "g"), Map.entry("gram", "g"), Map.entry("grams", "g"),
            Map.entry("kg", "kg"), Map.entry("kilo", "kg"), Map.entry("kilos", "kg"),
            Map.entry("ml", "ml"), Map.entry("millilitre", "ml"), Map.entry("millilitres", "ml"),
            Map.entry("l", "l"), Map.entry("litre", "l"), Map.entry("litres", "l"),
            Map.entry("liter", "l"), Map.entry("liters", "l"),
            Map.entry("tsp", "tsp"), Map.entry("teaspoon", "tsp"), Map.entry("teaspoons", "tsp"),
            Map.entry("tbsp", "tbsp"), Map.entry("tbs", "tbsp"), Map.entry("tblsp", "tbsp"),
            Map.entry("tbls", "tbsp"), Map.entry("tablespoon", "tbsp"), Map.entry("tablespoons", "tbsp"),
            Map.entry("cup", "cup"), Map.entry("cups", "cup"),
            Map.entry("oz", "oz"), Map.entry("ounce", "oz"), Map.entry("ounces", "oz"),
            Map.entry("lb", "lb"), Map.entry("lbs", "lb"), Map.entry("pound", "lb"), Map.entry("pounds", "lb"),
            Map.entry("clove", "clove"), Map.entry("cloves", "clove"),
            Map.entry("can", "can"), Map.entry("cans", "can"), Map.entry("tin", "can"), Map.entry("tins", "can"),
            Map.entry("sprig", "sprig"), Map.entry("sprigs", "sprig"),
            Map.entry("slice", "slice"), Map.entry("slices", "slice"),
            Map.entry("packet", "packet"), Map.entry("packets", "packet"),
            Map.entry("head", "head"), Map.entry("heads", "head"),
            Map.entry("bag", "bag"), Map.entry("bags", "bag"),
            Map.entry("bunch", "bunch"), Map.entry("bunches", "bunch"),
            Map.entry("pinch", "pinch"), Map.entry("handful", "handful"), Map.entry("dash", "dash"),
            Map.entry("splash", "splash"), Map.entry("knob", "knob"), Map.entry("drizzle", "drizzle"),
            Map.entry("sprinkling", "sprinkling"));

    /** Words that are a unit on their own, meaning one of them ("Pinch" = 1 pinch). */
    private static final java.util.Set<String> STANDALONE_UNITS = java.util.Set.of(
            "pinch", "handful", "dash", "splash", "knob", "drizzle", "sprinkling", "bunch");

    private MeasureParser() {
    }

    public static Parsed parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Parsed.NONE;
        }
        String text = raw.trim();
        Matcher number = NUMBER.matcher(text);
        if (!number.find()) {
            return standaloneUnit(text);
        }
        double quantity = toNumber(number.group(1));
        if (number.group(2) != null) {
            quantity = (quantity + Double.parseDouble(number.group(2))) / 2.0; // a range: use the midpoint
        }
        String rest = text.substring(number.end());
        Matcher word = FIRST_WORD.matcher(rest);
        String unit = null;
        if (word.find()) {
            unit = UNITS.get(word.group(1).toLowerCase(Locale.ROOT));
        }
        return new Parsed(BigDecimal.valueOf(quantity).setScale(3, RoundingMode.HALF_UP), unit);
    }

    private static Parsed standaloneUnit(String text) {
        Matcher word = FIRST_WORD.matcher(text);
        if (word.find()) {
            String w = word.group(1).toLowerCase(Locale.ROOT);
            if (STANDALONE_UNITS.contains(w)) {
                return new Parsed(BigDecimal.ONE.setScale(3), UNITS.get(w));
            }
        }
        return Parsed.NONE;
    }

    private static double toNumber(String token) {
        String t = token.trim();
        double total = 0;
        // trailing unicode fraction, e.g. "1½"
        char last = t.charAt(t.length() - 1);
        if (UNICODE_FRACTIONS.containsKey(last)) {
            total += UNICODE_FRACTIONS.get(last);
            t = t.substring(0, t.length() - 1).trim();
            if (t.isEmpty()) {
                return total;
            }
        }
        for (String part : t.split("\\s+")) {
            if (part.contains("/")) {
                String[] f = part.split("/");
                total += Double.parseDouble(f[0]) / Double.parseDouble(f[1]);
            } else {
                total += Double.parseDouble(part);
            }
        }
        return total;
    }
}
