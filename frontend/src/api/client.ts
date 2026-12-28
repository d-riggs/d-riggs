import type { Lookups, PopularWindow, RecipeDetail, RecipeFilters, RecipePage, RecipeSummary } from './types'

/** An error response from the API, with the HTTP status so callers can tell "not found" from "broken". */
export class ApiError extends Error {
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, init)
  if (!response.ok) {
    throw new ApiError(response.status, `Request failed (${response.status})`)
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}

/** Builds `?cuisine=a&cuisine=b&cursor=...`, skipping empty values. */
export function buildQuery(params: Record<string, string | number | string[] | undefined>): string {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (Array.isArray(value)) {
      value.forEach((v) => query.append(key, v))
    } else if (value !== undefined && value !== '') {
      query.append(key, String(value))
    }
  }
  const text = query.toString()
  return text ? `?${text}` : ''
}

export const api = {
  recipes: (filters: RecipeFilters, cursor?: string, limit?: number) =>
    request<RecipePage>(`/api/recipes${buildQuery({ ...filters, cursor, limit })}`),

  recipe: (slug: string) => request<RecipeDetail>(`/api/recipes/${encodeURIComponent(slug)}`),

  popular: (window: PopularWindow, limit?: number) =>
    request<RecipeSummary[]>(`/api/popular-recipes${buildQuery({ window, limit })}`),

  lookups: () => request<Lookups>('/api/lookups'),

  /** Tells the backend a recipe page was opened. Failures are ignored: a lost view must never break the page. */
  recordView: (slug: string) =>
    request<void>(`/api/recipes/${encodeURIComponent(slug)}/views`, { method: 'POST' }).catch(() => undefined),
}
