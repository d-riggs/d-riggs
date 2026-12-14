package com.douglas.riggs.importer.themealdb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.douglas.riggs.importer.RecipeSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Imports TheMealDB. Uses only their official API endpoints, as their terms require
 * (no website scraping).
 *
 * <p>The free key cannot list the whole database, so we search by first letter. That
 * is not guaranteed to reach every meal, so afterwards we cross-check against the
 * per-category lists and fetch any meal that the letter search missed.
 */
@Component
@EnableConfigurationProperties(TheMealDbProperties.class)
public class TheMealDbSource implements RecipeSource {

    private static final Logger log = LoggerFactory.getLogger(TheMealDbSource.class);

    private final TheMealDbClient client;
    private final TheMealDbMapper mapper = TheMealDbMapper.fromClasspath();

    public TheMealDbSource(TheMealDbClient client) {
        this.client = client;
    }

    @Override
    public String code() {
        return "themealdb";
    }

    @Override
    public String recipeSourceType() {
        return "THEMEALDB";
    }

    @Override
    public Batch fetch() {
        List<String> notes = new ArrayList<>();
        Map<String, Map<String, String>> byId = new LinkedHashMap<>();

        for (char letter = 'a'; letter <= 'z'; letter++) {
            client.searchByLetter(String.valueOf(letter)).forEach(m -> byId.putIfAbsent(m.get("idMeal"), m));
        }
        int fromLetters = byId.size();
        log.info("Letter search found {} meals", fromLetters);

        Set<String> inCategories = new LinkedHashSet<>();
        for (String category : client.categoryNames()) {
            inCategories.addAll(client.mealIdsInCategory(category));
        }

        Set<String> missing = new LinkedHashSet<>(inCategories);
        missing.removeAll(byId.keySet());
        int recovered = 0;
        for (String id : missing) {
            var found = client.lookup(id);
            if (found.isPresent()) {
                byId.put(id, found.get());
                recovered++;
            } else {
                notes.add("meal " + id + " is listed in a category but could not be fetched");
            }
        }

        Set<String> notListed = new LinkedHashSet<>(byId.keySet());
        notListed.removeAll(inCategories);
        notes.add("completeness check: letter search found " + fromLetters + ", category lists name "
                + inCategories.size() + "; recovered " + recovered + " missed by the letter search"
                + (notListed.isEmpty() ? "" : "; " + notListed.size() + " found by letter but in no category"));

        return new Batch(byId.values().stream().map(mapper::map).toList(), notes);
    }
}
