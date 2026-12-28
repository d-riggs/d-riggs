package com.douglas.riggs.recipe;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read-only SQL for the public recipe API. Only PUBLIC recipes and APPROVED lookup values / tags
 * are ever returned. User-supplied filter values are always bound parameters, never concatenated
 * into the SQL; the only text added to the query is the fixed fragments below.
 */
@Repository
class RecipeQueries {

    /** A summary plus the internal id the cursor needs (the id is not exposed in the API). */
    record SummaryRow(long id, RecipeSummary summary) {
    }

    private final JdbcClient jdbc;

    RecipeQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ---- list -----------------------------------------------------------------------

    /** Newest first. Pass {@code limit} = page size + 1 to learn whether another page exists. */
    List<SummaryRow> page(RecipeFilter filter, RecipeCursor after, int limit) {
        StringBuilder sql = new StringBuilder("""
                select r.id, r.slug, r.title, r.image_url, r.source, r.servings, r.prep_minutes, r.cook_minutes, r.created_at
                from recipes r
                where r.visibility = 'PUBLIC'
                """);
        Map<String, Object> params = new HashMap<>();

        if (after != null) {
            sql.append(" and (r.created_at, r.id) < (:afterCreatedAt, :afterId)\n");
            params.put("afterCreatedAt", after.createdAt().atOffset(java.time.ZoneOffset.UTC));
            params.put("afterId", after.id());
        }
        anyValue(sql, params, "cuisine", "cuisines", filter.cuisines());
        anyValue(sql, params, "protein", "proteins", filter.proteins());
        if (!filter.diets().isEmpty()) { // ALL of the requested diets: vegan AND gluten-free narrows, it does not widen
            sql.append("""
                     and (select count(distinct v.code)
                          from recipe_values rv
                          join lookup_values v on v.id = rv.value_id
                          join lookup_categories c on c.id = v.category_id
                          where rv.recipe_id = r.id and c.code = 'diet' and v.status = 'APPROVED'
                            and v.code in (:diets)) = :dietCount
                    """);
            params.put("diets", filter.diets());
            params.put("dietCount", filter.diets().size());
        }
        if (!filter.tags().isEmpty()) {
            sql.append("""
                     and exists (select 1 from recipe_tags rt join tags t on t.id = rt.tag_id
                                 where rt.recipe_id = r.id and t.status = 'APPROVED' and t.code in (:tags))
                    """);
            params.put("tags", filter.tags());
        }
        sql.append(" order by r.created_at desc, r.id desc limit :limit");
        params.put("limit", limit);

        List<Base> rows = jdbc.sql(sql.toString()).params(params).query(RecipeQueries::mapBase).list();
        return withLabels(rows);
    }

    private List<SummaryRow> withLabels(List<Base> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, Labels> labels = labelsFor(rows.stream().map(Base::id).toList());
        List<SummaryRow> result = new ArrayList<>();
        for (Base b : rows) {
            Labels l = labels.getOrDefault(b.id(), new Labels());
            result.add(new SummaryRow(b.id(), new RecipeSummary(b.slug(), b.title(), b.imageUrl(), b.source(),
                    b.servings(), b.prepMinutes(), b.cookMinutes(), b.createdAt().toInstant(),
                    l.cuisines, l.proteins, l.diets, l.tags)));
        }
        return result;
    }

    // ---- popular --------------------------------------------------------------------

    /**
     * Most viewed public recipes. AI-generated demo recipes are excluded so they cannot distort the
     * ranking. Recipes with no views in the window are not listed.
     *
     * @param since first UTC day included, or null for all time (which uses the running total)
     */
    List<RecipeSummary> popular(java.time.LocalDate since, int limit) {
        List<Long> ids;
        if (since == null) {
            ids = jdbc.sql("""
                    select r.id from recipes r
                    where r.visibility = 'PUBLIC' and r.source <> 'AI_GENERATED' and r.view_count > 0
                    order by r.view_count desc, r.id desc limit :limit
                    """).param("limit", limit).query(Long.class).list();
        } else {
            ids = jdbc.sql("""
                    select r.id from recipe_daily_views d join recipes r on r.id = d.recipe_id
                    where d.day >= :since and r.visibility = 'PUBLIC' and r.source <> 'AI_GENERATED'
                    group by r.id
                    order by sum(d.views) desc, r.id desc limit :limit
                    """).param("since", since).param("limit", limit).query(Long.class).list();
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Base> rows = jdbc.sql("""
                select r.id, r.slug, r.title, r.image_url, r.source, r.servings, r.prep_minutes, r.cook_minutes, r.created_at
                from recipes r where r.id in (:ids)
                """).param("ids", ids).query(RecipeQueries::mapBase).list();
        Map<Long, Base> byId = new HashMap<>();
        rows.forEach(b -> byId.put(b.id(), b));
        // restore the ranking order, which the id lookup does not preserve
        return withLabels(ids.stream().map(byId::get).toList()).stream().map(SummaryRow::summary).toList();
    }

    /** Appends "recipe has any of these values in this category". */
    private static void anyValue(StringBuilder sql, Map<String, Object> params, String category, String param, List<String> codes) {
        if (codes.isEmpty()) {
            return;
        }
        sql.append(" and exists (select 1 from recipe_values rv"
                + " join lookup_values v on v.id = rv.value_id"
                + " join lookup_categories c on c.id = v.category_id"
                + " where rv.recipe_id = r.id and c.code = '").append(category).append("'"
                + " and v.status = 'APPROVED' and v.code in (:").append(param).append("))\n");
        params.put(param, codes);
    }

    // ---- detail ---------------------------------------------------------------------

    Optional<RecipeDetail> detail(String slug) {
        record Row(Base base, String description, String instructions, OffsetDateTime updatedAt, String sourceUrl,
                String originalUrl, String videoUrl, String imageSourceUrl, Boolean imageCc, OffsetDateTime sourceModifiedAt) {
        }
        Optional<Row> found = jdbc.sql("""
                select r.id, r.slug, r.title, r.image_url, r.source, r.servings, r.prep_minutes, r.cook_minutes, r.created_at,
                       r.description, r.instructions, r.updated_at, r.source_url, r.original_url, r.video_url,
                       r.image_source_url, r.image_creative_commons, r.source_modified_at
                from recipes r where r.slug = :slug and r.visibility = 'PUBLIC'
                """)
                .param("slug", slug)
                .query((rs, n) -> new Row(mapBase(rs, n), rs.getString("description"), rs.getString("instructions"),
                        rs.getObject("updated_at", OffsetDateTime.class), rs.getString("source_url"),
                        rs.getString("original_url"), rs.getString("video_url"), rs.getString("image_source_url"),
                        rs.getObject("image_creative_commons", Boolean.class),
                        rs.getObject("source_modified_at", OffsetDateTime.class)))
                .optional();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Row r = found.get();
        Base b = r.base();
        Labels l = labelsFor(List.of(b.id())).getOrDefault(b.id(), new Labels());

        List<RecipeDetail.IngredientLine> ingredients = jdbc.sql("""
                select ri.position, i.name, ri.measure_text, ri.quantity, ri.unit, ri.note
                from recipe_ingredients ri join ingredients i on i.id = ri.ingredient_id
                where ri.recipe_id = :id order by ri.position
                """)
                .param("id", b.id())
                .query((rs, n) -> new RecipeDetail.IngredientLine(rs.getInt("position"), rs.getString("name"),
                        rs.getString("measure_text"), rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getString("note")))
                .list();

        return Optional.of(new RecipeDetail(b.slug(), b.title(), r.description(), r.instructions(), b.imageUrl(), b.source(),
                b.servings(), b.prepMinutes(), b.cookMinutes(), b.createdAt().toInstant(), r.updatedAt().toInstant(),
                l.cuisines, l.proteins, l.diets, l.allergens, l.tags, ingredients,
                Attributions.forSource(b.source(), r.sourceUrl()),
                r.originalUrl(), r.videoUrl(), r.imageSourceUrl(), r.imageCc(),
                r.sourceModifiedAt() == null ? null : r.sourceModifiedAt().toInstant()));
    }

    // ---- lookups --------------------------------------------------------------------

    Lookups lookups() {
        Map<String, List<Lookups.Item>> byCategory = new HashMap<>();
        // count(r.id) skips the NULLs the left join produces for private recipes, so only public ones are counted
        jdbc.sql("""
                select c.code as category, v.code, v.name, count(r.id) as recipe_count
                from lookup_values v
                join lookup_categories c on c.id = v.category_id
                left join recipe_values rv on rv.value_id = v.id
                left join recipes r on r.id = rv.recipe_id and r.visibility = 'PUBLIC'
                where v.status = 'APPROVED'
                group by c.code, v.code, v.name
                order by v.name
                """)
                .query((rs, n) -> Map.entry(rs.getString("category"),
                        new Lookups.Item(rs.getString("code"), rs.getString("name"), rs.getLong("recipe_count"))))
                .list()
                .forEach(e -> byCategory.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));

        List<Lookups.Item> tags = jdbc.sql("""
                select t.code, t.name, count(r.id) as recipe_count
                from tags t
                left join recipe_tags rt on rt.tag_id = t.id
                left join recipes r on r.id = rt.recipe_id and r.visibility = 'PUBLIC'
                where t.status = 'APPROVED'
                group by t.code, t.name
                order by t.name
                """)
                .query((rs, n) -> new Lookups.Item(rs.getString("code"), rs.getString("name"), rs.getLong("recipe_count")))
                .list();

        return new Lookups(byCategory.getOrDefault("cuisine", List.of()), byCategory.getOrDefault("protein", List.of()),
                byCategory.getOrDefault("diet", List.of()), byCategory.getOrDefault("allergen", List.of()), tags);
    }

    // ---- shared ---------------------------------------------------------------------

    private record Base(long id, String slug, String title, String imageUrl, String source, Integer servings,
            Integer prepMinutes, Integer cookMinutes, OffsetDateTime createdAt) {
    }

    private static Base mapBase(ResultSet rs, int rowNum) throws SQLException {
        return new Base(rs.getLong("id"), rs.getString("slug"), rs.getString("title"), rs.getString("image_url"),
                rs.getString("source"), rs.getObject("servings", Integer.class), rs.getObject("prep_minutes", Integer.class),
                rs.getObject("cook_minutes", Integer.class), rs.getObject("created_at", OffsetDateTime.class));
    }

    /** The labels (cuisines, proteins, diets, allergens, tags) of one recipe. */
    private static final class Labels {
        final List<Label> cuisines = new ArrayList<>();
        final List<Label> proteins = new ArrayList<>();
        final List<Label> diets = new ArrayList<>();
        final List<Label> allergens = new ArrayList<>();
        final List<Label> tags = new ArrayList<>();
    }

    /** Two queries for the whole page, instead of two per recipe. */
    private Map<Long, Labels> labelsFor(List<Long> recipeIds) {
        Map<Long, Labels> result = new LinkedHashMap<>();
        jdbc.sql("""
                select rv.recipe_id, c.code as category, v.code, v.name
                from recipe_values rv
                join lookup_values v on v.id = rv.value_id
                join lookup_categories c on c.id = v.category_id
                where rv.recipe_id in (:ids) and v.status = 'APPROVED'
                order by v.name
                """)
                .param("ids", recipeIds)
                .query(rs -> {
                    Labels l = result.computeIfAbsent(rs.getLong("recipe_id"), k -> new Labels());
                    Label label = new Label(rs.getString("code"), rs.getString("name"));
                    switch (rs.getString("category")) {
                        case "cuisine" -> l.cuisines.add(label);
                        case "protein" -> l.proteins.add(label);
                        case "diet" -> l.diets.add(label);
                        case "allergen" -> l.allergens.add(label);
                        default -> { /* a category the API does not expose yet */ }
                    }
                });
        jdbc.sql("""
                select rt.recipe_id, t.code, t.name
                from recipe_tags rt join tags t on t.id = rt.tag_id
                where rt.recipe_id in (:ids) and t.status = 'APPROVED'
                order by t.name
                """)
                .param("ids", recipeIds)
                .query(rs -> {
                    result.computeIfAbsent(rs.getLong("recipe_id"), k -> new Labels())
                            .tags.add(new Label(rs.getString("code"), rs.getString("name")));
                });
        return result;
    }
}
