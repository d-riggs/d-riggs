// These mirror the backend's response records (backend/src/main/java/com/douglas/riggs/recipe).

export interface Label {
  code: string
  name: string
}

export type RecipeSource = 'USER' | 'THEMEALDB' | 'AI_GENERATED'

export interface RecipeSummary {
  slug: string
  title: string
  imageUrl: string | null
  source: RecipeSource
  servings: number | null
  prepMinutes: number | null
  cookMinutes: number | null
  createdAt: string
  cuisines: Label[]
  proteins: Label[]
  diets: Label[]
  tags: Label[]
}

export interface RecipePage {
  items: RecipeSummary[]
  /** Pass back as `cursor` for the next page; null means no more. */
  nextCursor: string | null
}

export interface IngredientLine {
  position: number
  name: string
  measureText: string | null
  quantity: number | null
  unit: string | null
  note: string | null
}

export interface RecipeDetail {
  slug: string
  title: string
  description: string | null
  instructions: string
  imageUrl: string | null
  source: RecipeSource
  servings: number | null
  prepMinutes: number | null
  cookMinutes: number | null
  createdAt: string
  updatedAt: string
  cuisines: Label[]
  proteins: Label[]
  diets: Label[]
  /** What the recipe is KNOWN to contain. Empty means "nothing recorded", not "allergen-free". */
  allergens: Label[]
  tags: Label[]
  ingredients: IngredientLine[]
  attribution: { text: string; url: string } | null
  originalUrl: string | null
  videoUrl: string | null
  imageSourceUrl: string | null
  imageCreativeCommons: boolean | null
  sourceModifiedAt: string | null
}

export interface LookupItem {
  code: string
  name: string
  recipeCount: number
}

export interface Lookups {
  cuisines: LookupItem[]
  proteins: LookupItem[]
  diets: LookupItem[]
  allergens: LookupItem[]
  tags: LookupItem[]
}

export type PopularWindow = 'today' | 'week' | 'month' | 'year' | 'all'

/** The filters the recipe list accepts. Each is a list of lookup codes. */
export interface RecipeFilters {
  cuisine: string[]
  protein: string[]
  diet: string[]
  tag: string[]
}
