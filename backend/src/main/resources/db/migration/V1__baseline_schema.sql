-- Baseline catalog schema: controlled vocabularies, recipes, ingredients, nutrition.
--
-- Naming convention (every constraint is named so later migrations can alter it):
--   pk_<table>, uq_<table>_<cols>, fk_<table>_<target or cols>, chk_<table>_<column>
--
-- Deliberately NOT here yet (added by later migrations when the feature lands):
--   * users and the FK on recipes.author_id  (auth step)
--   * the pgvector extension and recipes.embedding column (search step; the
--     dimension depends on the embedding model chosen then)
--   * bookmarks, collections, comments, follows, notifications

-- ---------------------------------------------------------------------------
-- Controlled vocabularies
-- ---------------------------------------------------------------------------

-- Generic lookup: one table of categories (cuisine, protein, diet, allergen)
-- and one of values. A value's code is unique only within its category
-- ("eggs" is both a protein and an allergen).
CREATE TABLE lookup_categories (
    id   SMALLINT GENERATED ALWAYS AS IDENTITY,
    code VARCHAR(64)  NOT NULL,
    name VARCHAR(100) NOT NULL,
    CONSTRAINT pk_lookup_categories PRIMARY KEY (id),
    CONSTRAINT uq_lookup_categories_code UNIQUE (code)
);

CREATE TABLE lookup_values (
    id          INTEGER GENERATED ALWAYS AS IDENTITY,
    category_id SMALLINT     NOT NULL,
    code        VARCHAR(64)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    -- Moderation: user-added values start PENDING and only APPROVED ones should
    -- appear in filters. Seed/import code must set APPROVED explicitly.
    status      VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    -- Audit columns. author_id is NULL for system/seed rows; the FK to users is
    -- added in the auth migration. updated_at is set by the application.
    author_id   BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_lookup_values PRIMARY KEY (id),
    CONSTRAINT chk_lookup_values_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT fk_lookup_values_category FOREIGN KEY (category_id)
        REFERENCES lookup_categories (id),
    CONSTRAINT uq_lookup_values_category_code UNIQUE (category_id, code)
);

-- Free-form tags (weeknight, one-pot, comfort food ...)
CREATE TABLE tags (
    id   INTEGER GENERATED ALWAYS AS IDENTITY,
    code VARCHAR(64)  NOT NULL,
    name VARCHAR(100) NOT NULL,
    -- Moderation: user-added values start PENDING and only APPROVED ones should
    -- appear in filters. Seed/import code must set APPROVED explicitly.
    status      VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    -- Audit columns. author_id is NULL for system/seed rows; the FK to users is
    -- added in the auth migration. updated_at is set by the application.
    author_id   BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_tags PRIMARY KEY (id),
    CONSTRAINT chk_tags_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT uq_tags_code UNIQUE (code)
);

-- ---------------------------------------------------------------------------
-- Ingredients
-- ---------------------------------------------------------------------------

CREATE TABLE ingredients (
    id                BIGINT GENERATED ALWAYS AS IDENTITY,
    name              VARCHAR(200) NOT NULL,
    -- NULL means "unknown", which must never be treated as "safe".
    contains_gluten   BOOLEAN,
    is_animal_product BOOLEAN,
    usda_fdc_id       INTEGER,
    -- Moderation: user-added values start PENDING and only APPROVED ones should
    -- appear in filters. Seed/import code must set APPROVED explicitly.
    status      VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    -- Audit columns. author_id is NULL for system/seed rows; the FK to users is
    -- added in the auth migration. updated_at is set by the application.
    author_id   BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_ingredients PRIMARY KEY (id),
    CONSTRAINT chk_ingredients_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);
CREATE UNIQUE INDEX uq_ingredients_name ON ingredients (LOWER(name));

-- Lookup values attached to an ingredient (in practice: allergens it contains).
CREATE TABLE ingredient_values (
    ingredient_id BIGINT  NOT NULL,
    value_id      INTEGER NOT NULL,
    CONSTRAINT pk_ingredient_values PRIMARY KEY (ingredient_id, value_id),
    CONSTRAINT fk_ingredient_values_ingredient FOREIGN KEY (ingredient_id)
        REFERENCES ingredients (id) ON DELETE CASCADE,
    CONSTRAINT fk_ingredient_values_value FOREIGN KEY (value_id)
        REFERENCES lookup_values (id)
);

-- ---------------------------------------------------------------------------
-- Recipes
-- ---------------------------------------------------------------------------

CREATE TABLE recipes (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    title           VARCHAR(255) NOT NULL,
    slug            VARCHAR(300) NOT NULL,
    description     TEXT,
    instructions    TEXT         NOT NULL,
    image_url       VARCHAR(1000),

    source          VARCHAR(20)  NOT NULL,
    source_id       VARCHAR(100),   -- id in the upstream system, for idempotent imports
    source_url      VARCHAR(1000),  -- attribution link

    author_id       BIGINT,         -- FK to users added in the auth migration
    visibility      VARCHAR(10)  NOT NULL DEFAULT 'PUBLIC',

    servings        INTEGER,
    prep_minutes    INTEGER,
    cook_minutes    INTEGER,

    view_count      BIGINT       NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT pk_recipes PRIMARY KEY (id),
    CONSTRAINT uq_recipes_slug UNIQUE (slug),
    CONSTRAINT chk_recipes_source
        CHECK (source IN ('USER', 'THEMEALDB', 'AI_GENERATED')),
    CONSTRAINT chk_recipes_visibility
        CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    CONSTRAINT chk_recipes_servings CHECK (servings > 0),
    CONSTRAINT chk_recipes_prep_minutes CHECK (prep_minutes >= 0),
    CONSTRAINT chk_recipes_cook_minutes CHECK (cook_minutes >= 0)
);

-- Makes imports re-runnable: the same upstream recipe can only exist once.
CREATE UNIQUE INDEX uq_recipes_source ON recipes (source, source_id)
    WHERE source_id IS NOT NULL;

-- Keyset pagination for "new" recipes (id is the tiebreaker).
-- Deliberately no index on view_count: it is updated constantly, and sorting a
-- small table is cheap. Windowed "popular" lists use recipe_daily_views.
CREATE INDEX idx_recipes_created ON recipes (created_at DESC, id DESC);

-- Views bucketed by day (UTC) so we can rank by today / 7 days / month / year.
-- Written by a batch flush (upsert that adds to `views`), never per page view.
-- All-time views stay in recipes.view_count, updated in the same flush.
CREATE TABLE recipe_daily_views (
    recipe_id BIGINT  NOT NULL,
    day       DATE    NOT NULL,
    views     INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT pk_recipe_daily_views PRIMARY KEY (recipe_id, day),
    CONSTRAINT fk_recipe_daily_views_recipe FOREIGN KEY (recipe_id)
        REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT chk_recipe_daily_views_views CHECK (views >= 0)
);
-- Window queries scan a date range and sum per recipe; INCLUDE makes them index-only.
CREATE INDEX idx_recipe_daily_views_day ON recipe_daily_views (day, recipe_id) INCLUDE (views);

CREATE TABLE recipe_ingredients (
    id            BIGINT GENERATED ALWAYS AS IDENTITY,
    recipe_id     BIGINT  NOT NULL,
    ingredient_id BIGINT  NOT NULL,
    position      INTEGER NOT NULL,
    measure_text  VARCHAR(200),     -- raw text, e.g. "1 cup", "a pinch"
    quantity      NUMERIC(10, 3),   -- parsed amount, when parseable
    unit          VARCHAR(50),
    CONSTRAINT pk_recipe_ingredients PRIMARY KEY (id),
    CONSTRAINT fk_recipe_ingredients_recipe FOREIGN KEY (recipe_id)
        REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_ingredients_ingredient FOREIGN KEY (ingredient_id)
        REFERENCES ingredients (id),
    CONSTRAINT uq_recipe_ingredients_recipe_position UNIQUE (recipe_id, position)
);
CREATE INDEX idx_recipe_ingredients_ingredient ON recipe_ingredients (ingredient_id);

CREATE TABLE recipe_tags (
    recipe_id BIGINT  NOT NULL,
    tag_id    INTEGER NOT NULL,
    CONSTRAINT pk_recipe_tags PRIMARY KEY (recipe_id, tag_id),
    CONSTRAINT fk_recipe_tags_recipe FOREIGN KEY (recipe_id)
        REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_tags_tag FOREIGN KEY (tag_id)
        REFERENCES tags (id)
);
CREATE INDEX idx_recipe_tags_tag ON recipe_tags (tag_id);

-- Lookup values on a recipe: its cuisines, proteins, diet labels and allergens
-- (any number of each).
-- Allergens mean "contains X"; a missing row means unknown, NOT "free from X".
CREATE TABLE recipe_values (
    recipe_id BIGINT  NOT NULL,
    value_id  INTEGER NOT NULL,
    CONSTRAINT pk_recipe_values PRIMARY KEY (recipe_id, value_id),
    CONSTRAINT fk_recipe_values_recipe FOREIGN KEY (recipe_id)
        REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_values_value FOREIGN KEY (value_id)
        REFERENCES lookup_values (id)
);
-- "Recipes with value X" (the recipe's own values come from the primary key).
CREATE INDEX idx_recipe_values_value ON recipe_values (value_id, recipe_id);

-- Per-serving nutrition. Macro ratios are computed from grams, not stored.
CREATE TABLE recipe_nutrition (
    recipe_id       BIGINT       NOT NULL,
    calories        NUMERIC(8, 2),
    protein_g       NUMERIC(8, 2),
    carbs_g         NUMERIC(8, 2),
    fat_g           NUMERIC(8, 2),
    saturated_fat_g NUMERIC(8, 2),
    fiber_g         NUMERIC(8, 2),
    sugar_g         NUMERIC(8, 2),
    sodium_mg       NUMERIC(8, 2),
    source          VARCHAR(20)  NOT NULL,
    computed_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_recipe_nutrition PRIMARY KEY (recipe_id),
    CONSTRAINT fk_recipe_nutrition_recipe FOREIGN KEY (recipe_id)
        REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT chk_recipe_nutrition_source
        CHECK (source IN ('COMPUTED', 'ESTIMATED_AI', 'AUTHOR_PROVIDED'))
);
CREATE INDEX idx_recipe_nutrition_calories ON recipe_nutrition (calories);
CREATE INDEX idx_recipe_nutrition_protein  ON recipe_nutrition (protein_g);
