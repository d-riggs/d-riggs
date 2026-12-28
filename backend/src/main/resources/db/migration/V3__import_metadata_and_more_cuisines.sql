-- V3: what the recipe importer needs.
--   * Source metadata on recipes. TheMealDB's terms ask us to credit them and keep
--     per-item copyright / Creative Commons information, so we store it instead
--     of discarding it.
--   * A free-text note on recipe ingredients ("beaten", "finely chopped").
--   * More cuisines, so every country that appears in the TheMealDB data has a
--     sensible home. Countries with at least 4 recipes get their own cuisine;
--     small island nations map to the broader Caribbean region instead.
--
-- V1 and V2 have been applied to databases and must not be edited; changes go
-- in new migrations like this one.

ALTER TABLE recipes
    ADD COLUMN original_url           VARCHAR(1000),  -- the recipe's original website, if the source gives one
    ADD COLUMN image_source_url        VARCHAR(1000),  -- where the image came from, if the source says
    ADD COLUMN image_creative_commons  BOOLEAN,        -- NULL = unknown, never assumed to be licensed
    ADD COLUMN video_url               VARCHAR(1000),
    ADD COLUMN source_modified_at      TIMESTAMPTZ;    -- when the source last changed the recipe

ALTER TABLE recipe_ingredients
    ADD COLUMN note VARCHAR(200);

INSERT INTO lookup_values (category_id, code, name, status)
SELECT c.id, v.code, v.name, 'APPROVED'
FROM (VALUES
    -- countries (4 or more TheMealDB recipes each)
    ('cuisine', 'norwegian', 'Norwegian'),
    ('cuisine', 'cambodian', 'Cambodian'),
    ('cuisine', 'colombian', 'Colombian'),
    ('cuisine', 'australian', 'Australian'),
    ('cuisine', 'algerian', 'Algerian'),
    ('cuisine', 'saudi-arabian', 'Saudi Arabian'),
    ('cuisine', 'albanian', 'Albanian'),
    ('cuisine', 'argentine', 'Argentine'),
    ('cuisine', 'venezuelan', 'Venezuelan'),
    ('cuisine', 'danish', 'Danish'),
    ('cuisine', 'bulgarian', 'Bulgarian'),
    ('cuisine', 'chilean', 'Chilean'),
    ('cuisine', 'afghan', 'Afghan'),
    ('cuisine', 'costa-rican', 'Costa Rican'),
    ('cuisine', 'belgian', 'Belgian'),
    ('cuisine', 'estonian', 'Estonian'),
    ('cuisine', 'syrian', 'Syrian'),
    ('cuisine', 'cuban', 'Cuban'),
    ('cuisine', 'slovak', 'Slovak'),
    ('cuisine', 'austrian', 'Austrian'),
    ('cuisine', 'armenian', 'Armenian'),
    ('cuisine', 'laotian', 'Laotian'),
    -- broader regions
    ('cuisine', 'south-asian', 'South Asian'),
    ('cuisine', 'east-asian', 'East Asian'),
    -- one more protein
    ('protein', 'goat', 'Goat')
) AS v (category, code, name)
JOIN lookup_categories c ON c.code = v.category;
