package com.douglas.riggs.importer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What an import run did, and what a person should look at afterwards. */
public class ImportReport {

    private static final int MAX_LISTED = 15;

    public final String source;
    public final List<String> notes = new ArrayList<>();
    public int fetched;
    public int inserted;
    public int updated;
    public int ingredientRows;
    public int ingredientsCreated;
    /** "Chicken Breasts" -> "Chicken Breast": names merged into an existing ingredient. */
    public final Map<String, String> mergedIngredients = new LinkedHashMap<>();
    /** Mapping gaps: a label the source used that we have no mapping for. */
    public final Map<String, Integer> unmappedLabels = new TreeMap<>();
    /** Measures that gave neither a quantity nor a unit (many are fine: "to taste"). */
    public final Map<String, Integer> unparsedMeasures = new TreeMap<>();
    public final List<String> failures = new ArrayList<>();

    public ImportReport(String source) {
        this.source = source;
    }

    public int failed() {
        return failures.size();
    }

    /** Adds the tallies of one successfully committed recipe to this run's totals. */
    void absorb(ImportReport recipe) {
        inserted += recipe.inserted;
        updated += recipe.updated;
        ingredientRows += recipe.ingredientRows;
        ingredientsCreated += recipe.ingredientsCreated;
        mergedIngredients.putAll(recipe.mergedIngredients);
        recipe.unmappedLabels.forEach((k, v) -> unmappedLabels.merge(k, v, Integer::sum));
        recipe.unparsedMeasures.forEach((k, v) -> unparsedMeasures.merge(k, v, Integer::sum));
    }

    public String summary() {
        StringBuilder sb = new StringBuilder("\n===== Import report: ").append(source).append(" =====\n");
        sb.append("fetched from source : ").append(fetched).append('\n');
        sb.append("recipes inserted    : ").append(inserted).append('\n');
        sb.append("recipes updated     : ").append(updated).append('\n');
        sb.append("recipes failed      : ").append(failed()).append('\n');
        sb.append("ingredient rows     : ").append(ingredientRows).append('\n');
        sb.append("new ingredients     : ").append(ingredientsCreated).append('\n');
        sb.append("merged into existing: ").append(mergedIngredients.size()).append(" distinct names\n");
        notes.forEach(n -> sb.append("note: ").append(n).append('\n'));
        if (!unmappedLabels.isEmpty()) {
            sb.append("UNMAPPED labels (need a mapping): ").append(unmappedLabels).append('\n');
        }
        if (!unparsedMeasures.isEmpty()) {
            sb.append("measures with no quantity/unit (").append(unparsedMeasures.values().stream().mapToInt(i -> i).sum())
                    .append(" rows), most common: ").append(top(unparsedMeasures)).append('\n');
        }
        if (!mergedIngredients.isEmpty()) {
            sb.append("sample ingredient merges: ")
                    .append(mergedIngredients.entrySet().stream().limit(MAX_LISTED)
                            .map(e -> e.getKey() + " -> " + e.getValue()).toList())
                    .append('\n');
        }
        failures.stream().limit(MAX_LISTED).forEach(f -> sb.append("FAILED ").append(f).append('\n'));
        return sb.toString();
    }

    private static List<String> top(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(MAX_LISTED).map(e -> e.getKey() + " x" + e.getValue()).toList();
    }
}
