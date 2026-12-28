package com.douglas.riggs.recipe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class RecipeService {

    static final int DEFAULT_LIMIT = 24;
    static final int MAX_LIMIT = 50;
    private static final int MAX_VALUES_PER_FILTER = 10;
    /** Lookup codes and slugs are lower-case letters, digits and hyphens. */
    private static final Pattern CODE = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");

    /** Slugs are lower-case letters, digits and hyphens (see Slugs.slugify), up to 300 characters. */
    private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9-]*");

    private final RecipeQueries queries;
    private final ViewTracker views;
    private final java.time.Clock clock;

    RecipeService(RecipeQueries queries, ViewTracker views, java.time.Clock clock) {
        this.queries = queries;
        this.views = views;
        this.clock = clock;
    }

    RecipePage list(List<String> cuisines, List<String> proteins, List<String> diets, List<String> tags,
            String cursor, Integer limit) {
        RecipeFilter filter = new RecipeFilter(
                codes("cuisine", cuisines), codes("protein", proteins), codes("diet", diets), codes("tag", tags));
        RecipeCursor after = cursor == null || cursor.isBlank() ? null : decode(cursor);
        int pageSize = pageSize(limit);

        // ask for one extra row: if it comes back, there is another page
        List<RecipeQueries.SummaryRow> rows = queries.page(filter, after, pageSize + 1);
        boolean more = rows.size() > pageSize;
        List<RecipeQueries.SummaryRow> pageRows = more ? rows.subList(0, pageSize) : rows;

        String nextCursor = null;
        if (more) {
            RecipeQueries.SummaryRow last = pageRows.get(pageRows.size() - 1);
            nextCursor = new RecipeCursor(last.summary().createdAt(), last.id()).encode();
        }
        return new RecipePage(pageRows.stream().map(RecipeQueries.SummaryRow::summary).toList(), nextCursor);
    }

    Optional<RecipeDetail> detail(String slug) {
        if (slug == null || slug.length() > 300 || !SLUG.matcher(slug).matches()) {
            return Optional.empty();
        }
        return queries.detail(slug);
    }

    /** @param window today, week, month, year or all (case-insensitive); null means week */
    List<RecipeSummary> popular(String window, Integer limit) {
        PopularWindow w = PopularWindow.parse(window).orElseThrow(() -> bad("window must be one of today, week, month, year, all"));
        return queries.popular(w.since(java.time.LocalDate.now(clock)), pageSize(limit));
    }

    /** @return false if there is no such public recipe */
    boolean recordView(String slug, String client, String userAgent) {
        if (slug == null || slug.length() > 300 || !SLUG.matcher(slug).matches()) {
            return false;
        }
        return views.record(slug, client, userAgent);
    }

    Lookups lookups() {
        return queries.lookups();
    }

    private static int pageSize(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1) {
            throw bad("limit must be at least 1");
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private static RecipeCursor decode(String cursor) {
        try {
            return RecipeCursor.decode(cursor);
        } catch (IllegalArgumentException e) {
            throw bad("invalid cursor");
        }
    }

    /** Lower-cases, de-duplicates and validates filter values. A malformed value is a client error. */
    private static List<String> codes(String name, List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        LinkedHashSet<String> clean = new LinkedHashSet<>();
        for (String value : raw) {
            String code = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
            if (code.isEmpty()) {
                continue;
            }
            if (!CODE.matcher(code).matches()) {
                throw bad("invalid " + name + " value");
            }
            clean.add(code);
        }
        if (clean.size() > MAX_VALUES_PER_FILTER) {
            throw bad("at most " + MAX_VALUES_PER_FILTER + " " + name + " values");
        }
        return new ArrayList<>(clean);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
