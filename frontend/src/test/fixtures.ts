import type { Lookups, RecipeDetail, RecipeSummary } from '../api/types'

export function summary(over: Partial<RecipeSummary> = {}): RecipeSummary {
  return {
    slug: 'chicken-couscous', title: 'Chicken Couscous', imageUrl: 'https://img.test/a.jpg', source: 'THEMEALDB',
    servings: null, prepMinutes: null, cookMinutes: null, createdAt: '2026-12-13T10:00:00Z',
    cuisines: [{ code: 'moroccan', name: 'Moroccan' }], proteins: [{ code: 'chicken', name: 'Chicken' }],
    diets: [], tags: [], ...over,
  }
}

export function detail(over: Partial<RecipeDetail> = {}): RecipeDetail {
  return {
    ...summary(), description: null, instructions: 'Heat the oil.\nAdd the onion.', updatedAt: '2026-12-13T10:00:00Z',
    allergens: [], ingredients: [
      { position: 1, name: 'Olive Oil', measureText: '1 tbsp', quantity: 1, unit: 'tbsp', note: null },
      { position: 2, name: 'Onion', measureText: '1', quantity: 1, unit: null, note: 'chopped' },
    ],
    attribution: { text: 'Recipe data and imagery: TheMealDB', url: 'https://www.themealdb.com/meal/1' },
    originalUrl: null, videoUrl: null, imageSourceUrl: null, imageCreativeCommons: null, sourceModifiedAt: null, ...over,
  }
}

export const lookups: Lookups = {
  cuisines: [{ code: 'moroccan', name: 'Moroccan', recipeCount: 3 }, { code: 'italian', name: 'Italian', recipeCount: 5 }],
  proteins: [{ code: 'chicken', name: 'Chicken', recipeCount: 4 }],
  diets: [{ code: 'vegan', name: 'Vegan', recipeCount: 2 }, { code: 'halal', name: 'Halal', recipeCount: 0 }],
  allergens: [], tags: [],
}
