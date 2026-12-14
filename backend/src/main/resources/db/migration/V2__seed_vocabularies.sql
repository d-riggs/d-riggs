-- Reference data. Codes are stable identifiers; names are for display.
-- Cuisines mix countries and broader regions (a recipe can have several, e.g. a
-- Moroccan dish can also be mediterranean and african). The TheMealDB importer
-- maps its "area" values onto these codes; it does not need to match one-to-one.

INSERT INTO lookup_categories (code, name) VALUES
    ('cuisine',  'Cuisine'),
    ('protein',  'Protein'),
    ('diet',     'Diet'),
    ('allergen', 'Allergen');

INSERT INTO lookup_values (category_id, code, name, status)
SELECT c.id, v.code, v.name, 'APPROVED'
FROM (VALUES
    -- cuisines
    ('cuisine', 'american', 'American'),
    ('cuisine', 'british', 'British'),
    ('cuisine', 'canadian', 'Canadian'),
    ('cuisine', 'chinese', 'Chinese'),
    ('cuisine', 'croatian', 'Croatian'),
    ('cuisine', 'dutch', 'Dutch'),
    ('cuisine', 'egyptian', 'Egyptian'),
    ('cuisine', 'filipino', 'Filipino'),
    ('cuisine', 'french', 'French'),
    ('cuisine', 'greek', 'Greek'),
    ('cuisine', 'indian', 'Indian'),
    ('cuisine', 'irish', 'Irish'),
    ('cuisine', 'italian', 'Italian'),
    ('cuisine', 'jamaican', 'Jamaican'),
    ('cuisine', 'japanese', 'Japanese'),
    ('cuisine', 'kenyan', 'Kenyan'),
    ('cuisine', 'malaysian', 'Malaysian'),
    ('cuisine', 'mexican', 'Mexican'),
    ('cuisine', 'moroccan', 'Moroccan'),
    ('cuisine', 'polish', 'Polish'),
    ('cuisine', 'portuguese', 'Portuguese'),
    ('cuisine', 'russian', 'Russian'),
    ('cuisine', 'spanish', 'Spanish'),
    ('cuisine', 'thai', 'Thai'),
    ('cuisine', 'tunisian', 'Tunisian'),
    ('cuisine', 'turkish', 'Turkish'),
    ('cuisine', 'ukrainian', 'Ukrainian'),
    ('cuisine', 'uruguayan', 'Uruguayan'),
    ('cuisine', 'vietnamese', 'Vietnamese'),
    ('cuisine', 'brazilian', 'Brazilian'),
    ('cuisine', 'peruvian', 'Peruvian'),
    ('cuisine', 'korean', 'Korean'),
    ('cuisine', 'german', 'German'),
    ('cuisine', 'lebanese', 'Lebanese'),
    ('cuisine', 'ethiopian', 'Ethiopian'),
    ('cuisine', 'indonesian', 'Indonesian'),
    ('cuisine', 'pakistani', 'Pakistani'),
    ('cuisine', 'southern-us', 'Southern US'),
    ('cuisine', 'cajun-creole', 'Cajun & Creole'),
    ('cuisine', 'tex-mex', 'Tex-Mex'),
    -- broader regions
    ('cuisine', 'mediterranean', 'Mediterranean'),
    ('cuisine', 'middle-eastern', 'Middle Eastern'),
    ('cuisine', 'latin-american', 'Latin American'),
    ('cuisine', 'caribbean', 'Caribbean'),
    ('cuisine', 'african', 'African'),
    ('cuisine', 'southeast-asian', 'Southeast Asian'),
    ('cuisine', 'nordic', 'Nordic'),
    ('cuisine', 'eastern-european', 'Eastern European'),
    -- proteins (a recipe with no protein simply has no protein rows)
    ('protein', 'chicken', 'Chicken'),
    ('protein', 'beef', 'Beef'),
    ('protein', 'pork', 'Pork'),
    ('protein', 'lamb', 'Lamb'),
    ('protein', 'turkey', 'Turkey'),
    ('protein', 'fish', 'Fish'),
    ('protein', 'seafood', 'Shellfish & seafood'),
    ('protein', 'eggs', 'Eggs'),
    ('protein', 'tofu', 'Tofu & soy'),
    ('protein', 'legumes', 'Beans & legumes'),
    -- diets
    ('diet', 'vegetarian', 'Vegetarian'),
    ('diet', 'vegan', 'Vegan'),
    ('diet', 'pescatarian', 'Pescatarian'),
    ('diet', 'gluten-free', 'Gluten-free'),
    ('diet', 'dairy-free', 'Dairy-free'),
    ('diet', 'nut-free', 'Nut-free'),
    ('diet', 'low-carb', 'Low-carb'),
    ('diet', 'keto', 'Keto'),
    ('diet', 'halal', 'Halal'),
    ('diet', 'kosher', 'Kosher'),
    -- the major allergens (stored as "contains X")
    ('allergen', 'milk', 'Milk'),
    ('allergen', 'eggs', 'Eggs'),
    ('allergen', 'fish', 'Fish'),
    ('allergen', 'shellfish', 'Shellfish'),
    ('allergen', 'tree-nuts', 'Tree nuts'),
    ('allergen', 'peanuts', 'Peanuts'),
    ('allergen', 'wheat', 'Wheat'),
    ('allergen', 'soy', 'Soy'),
    ('allergen', 'sesame', 'Sesame')
) AS v (category, code, name)
JOIN lookup_categories c ON c.code = v.category;
