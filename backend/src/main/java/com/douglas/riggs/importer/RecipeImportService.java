package com.douglas.riggs.importer;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shared import pipeline: takes recipes in the common {@link SourceRecipe} shape and
 * writes them to our tables. Safe to run repeatedly: a recipe is identified by
 * (source, source_id), so a second run updates instead of duplicating.
 *
 * <p>Each recipe is saved in its own transaction, so one bad recipe cannot undo the rest.
 * Imported rows are marked APPROVED (the column default is PENDING, for user-added values).
 *
 * <p>On re-import this service replaces a recipe's ingredients, tags, cuisines and
 * proteins. It never removes diet or allergen links, which later features may add.
 */
@Service
public class RecipeImportService {

    private static final Logger log = LoggerFactory.getLogger(RecipeImportService.class);
    private static final int MAX_SLUG = 250;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    public RecipeImportService(JdbcClient jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public ImportReport run(RecipeSource source) {
        ImportReport report = new ImportReport(source.code());
        Map<String, Integer> lookupIds = loadLookupIds();

        RecipeSource.Batch batch = source.fetch();
        report.notes.addAll(batch.notes());
        report.fetched = batch.recipes().size();

        int done = 0;
        for (SourceRecipe recipe : batch.recipes()) {
            ImportReport local = new ImportReport(source.code());
            try {
                tx.executeWithoutResult(status -> importOne(source.recipeSourceType(), recipe, lookupIds, local));
                report.absorb(local); // only counted once the transaction has committed
            } catch (RuntimeException e) {
                report.failures.add(recipe.sourceId() + " \"" + recipe.title() + "\": " + e);
                log.warn("Failed to import {} ({})", recipe.sourceId(), recipe.title(), e);
            }
            if (++done % 100 == 0) {
                log.info("Imported {}/{} recipes", done, report.fetched);
            }
        }
        log.info(report.summary());
        return report;
    }

    private Map<String, Integer> loadLookupIds() {
        Map<String, Integer> ids = new HashMap<>();
        jdbc.sql("""
                select c.code || '/' || v.code, v.id
                from lookup_values v join lookup_categories c on c.id = v.category_id
                where v.status = 'APPROVED'
                """)
                .query((rs, n) -> Map.entry(rs.getString(1), rs.getInt(2)))
                .list()
                .forEach(e -> ids.put(e.getKey(), e.getValue()));
        return ids;
    }

    private void importOne(String sourceType, SourceRecipe r, Map<String, Integer> lookupIds, ImportReport local) {
        long recipeId = upsertRecipe(sourceType, r, local);
        replaceIngredients(recipeId, r, local);
        replaceLookups(recipeId, r, lookupIds, local);
        replaceTags(recipeId, r);
        r.warnings().forEach(w -> local.unmappedLabels.merge(w, 1, Integer::sum));
    }

    // ---- the recipe row -------------------------------------------------------------

    private long upsertRecipe(String sourceType, SourceRecipe r, ImportReport local) {
        Long existing = jdbc.sql("select id from recipes where source = :source and source_id = :sourceId")
                .param("source", sourceType)
                .param("sourceId", r.sourceId())
                .query(Long.class)
                .optional()
                .orElse(null);

        OffsetDateTime modified = r.modifiedAt() == null ? null : r.modifiedAt().atOffset(ZoneOffset.UTC);

        if (existing != null) {
            // The slug is deliberately left alone, so recipe URLs stay stable.
            jdbc.sql("""
                    update recipes set title = :title, instructions = :instructions, image_url = :imageUrl,
                        source_url = :sourceUrl, original_url = :originalUrl, image_source_url = :imageSourceUrl,
                        image_creative_commons = :imageCc, video_url = :videoUrl,
                        source_modified_at = :modifiedAt, updated_at = now()
                    where id = :id
                    """)
                    .param("id", existing)
                    .param("title", r.title())
                    .param("instructions", r.instructions())
                    .param("imageUrl", r.imageUrl())
                    .param("sourceUrl", r.sourceUrl())
                    .param("originalUrl", r.originalUrl())
                    .param("imageSourceUrl", r.imageSourceUrl())
                    .param("imageCc", r.imageCreativeCommons())
                    .param("videoUrl", r.videoUrl())
                    .param("modifiedAt", modified)
                    .update();
            local.updated++;
            return existing;
        }

        Long id = jdbc.sql("""
                insert into recipes (title, slug, instructions, image_url, source, source_id, source_url,
                    original_url, image_source_url, image_creative_commons, video_url, source_modified_at)
                values (:title, :slug, :instructions, :imageUrl, :source, :sourceId, :sourceUrl,
                    :originalUrl, :imageSourceUrl, :imageCc, :videoUrl, :modifiedAt)
                returning id
                """)
                .param("title", r.title())
                .param("slug", uniqueSlug(r.title(), r.sourceId()))
                .param("instructions", r.instructions())
                .param("imageUrl", r.imageUrl())
                .param("source", sourceType)
                .param("sourceId", r.sourceId())
                .param("sourceUrl", r.sourceUrl())
                .param("originalUrl", r.originalUrl())
                .param("imageSourceUrl", r.imageSourceUrl())
                .param("imageCc", r.imageCreativeCommons())
                .param("videoUrl", r.videoUrl())
                .param("modifiedAt", modified)
                .query(Long.class)
                .single();
        local.inserted++;
        return id;
    }

    private String uniqueSlug(String title, String sourceId) {
        String base = Slugs.slugify(title, MAX_SLUG);
        if (!slugTaken(base)) {
            return base;
        }
        String withId = base + "-" + Slugs.slugify(sourceId, 40);
        if (!slugTaken(withId)) {
            return withId;
        }
        for (int i = 2; ; i++) {
            String candidate = withId + "-" + i;
            if (!slugTaken(candidate)) {
                return candidate;
            }
        }
    }

    private boolean slugTaken(String slug) {
        return jdbc.sql("select count(*) from recipes where slug = :slug")
                .param("slug", slug).query(Long.class).single() > 0;
    }

    // ---- ingredients ----------------------------------------------------------------

    private void replaceIngredients(long recipeId, SourceRecipe r, ImportReport local) {
        jdbc.sql("delete from recipe_ingredients where recipe_id = :id").param("id", recipeId).update();
        int position = 0;
        for (SourceRecipe.Ingredient line : r.ingredients()) {
            if (line.name() == null || line.name().isBlank()) {
                continue;
            }
            IngredientNames.Normalized name = IngredientNames.normalize(line.name());
            long ingredientId = resolveIngredient(name.name(), local);

            String measureText = trimTo(line.measure(), 200);
            MeasureParser.Parsed parsed = MeasureParser.parse(line.measure());
            if (measureText != null && parsed.quantity() == null && parsed.unit() == null) {
                local.unparsedMeasures.merge(measureText.toLowerCase(), 1, Integer::sum);
            }

            jdbc.sql("""
                    insert into recipe_ingredients (recipe_id, ingredient_id, position, measure_text, quantity, unit, note)
                    values (:recipeId, :ingredientId, :position, :measureText, :quantity, :unit, :note)
                    """)
                    .param("recipeId", recipeId)
                    .param("ingredientId", ingredientId)
                    .param("position", ++position)
                    .param("measureText", measureText)
                    .param("quantity", parsed.quantity())
                    .param("unit", parsed.unit())
                    .param("note", name.note())
                    .update();
            local.ingredientRows++;
        }
    }

    /**
     * Finds the ingredient, reusing an existing singular/plural variant if there is one,
     * and creates it (APPROVED, with unknown allergen/gluten data) if there is not.
     */
    private long resolveIngredient(String name, ImportReport local) {
        List<String> keys = IngredientNames.lookupKeys(name);
        record Existing(String key, long id, String name) {
        }
        List<Existing> found = jdbc.sql("select lower(name), id, name from ingredients where lower(name) in (:keys)")
                .param("keys", keys)
                .query((rs, n) -> new Existing(rs.getString(1), rs.getLong(2), rs.getString(3)))
                .list();
        for (String key : keys) { // keys are ordered most-preferred first
            for (Existing e : found) {
                if (e.key().equals(key)) {
                    if (!key.equals(keys.get(0))) {
                        local.mergedIngredients.put(name, e.name());
                    }
                    return e.id();
                }
            }
        }
        Long created = jdbc.sql("""
                insert into ingredients (name, status) values (:name, 'APPROVED')
                on conflict (lower(name)) do nothing
                returning id
                """)
                .param("name", name)
                .query(Long.class)
                .optional()
                .orElse(null);
        if (created != null) {
            local.ingredientsCreated++;
            return created;
        }
        return jdbc.sql("select id from ingredients where lower(name) = lower(:name)")
                .param("name", name).query(Long.class).single();
    }

    // ---- cuisines, proteins, diets --------------------------------------------------

    private void replaceLookups(long recipeId, SourceRecipe r, Map<String, Integer> lookupIds, ImportReport local) {
        jdbc.sql("""
                delete from recipe_values rv using lookup_values v, lookup_categories c
                where v.category_id = c.id and rv.value_id = v.id
                  and rv.recipe_id = :id and c.code in ('cuisine', 'protein')
                """)
                .param("id", recipeId).update();

        Set<String> seen = new LinkedHashSet<>();
        for (SourceRecipe.LookupRef ref : r.lookups()) {
            String key = ref.category() + "/" + ref.code();
            if (!seen.add(key)) {
                continue;
            }
            Integer valueId = lookupIds.get(key);
            if (valueId == null) {
                local.unmappedLabels.merge("lookup value missing: " + key, 1, Integer::sum);
                continue;
            }
            jdbc.sql("insert into recipe_values (recipe_id, value_id) values (:r, :v) on conflict do nothing")
                    .param("r", recipeId).param("v", valueId).update();
        }
    }

    // ---- tags -----------------------------------------------------------------------

    private void replaceTags(long recipeId, SourceRecipe r) {
        jdbc.sql("delete from recipe_tags where recipe_id = :id").param("id", recipeId).update();
        Set<String> seen = new LinkedHashSet<>();
        for (String tag : r.tags()) {
            String name = trimTo(tag, 100);
            if (name == null) {
                continue;
            }
            String code = Slugs.slugify(name, 64);
            if (!seen.add(code)) {
                continue;
            }
            jdbc.sql("insert into tags (code, name, status) values (:code, :name, 'APPROVED') on conflict (code) do nothing")
                    .param("code", code).param("name", name).update();
            Integer tagId = jdbc.sql("select id from tags where code = :code")
                    .param("code", code).query(Integer.class).single();
            jdbc.sql("insert into recipe_tags (recipe_id, tag_id) values (:r, :t) on conflict do nothing")
                    .param("r", recipeId).param("t", tagId).update();
        }
    }

    private static String trimTo(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
