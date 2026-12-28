import type { RecipeFilters } from './api/types'

export const NO_FILTERS: RecipeFilters = { cuisine: [], protein: [], diet: [], tag: [] }

const KEYS = ['cuisine', 'protein', 'diet', 'tag'] as const

/** Reads filters from the URL, so a filtered list can be bookmarked or shared. */
export function filtersFromParams(params: URLSearchParams): RecipeFilters {
  const result: RecipeFilters = { cuisine: [], protein: [], diet: [], tag: [] }
  for (const key of KEYS) {
    result[key] = params
      .getAll(key)
      .flatMap((v) => v.split(','))
      .map((v) => v.trim().toLowerCase())
      .filter((v, i, all) => v !== '' && all.indexOf(v) === i)
  }
  return result
}

export function filtersToParams(filters: RecipeFilters): URLSearchParams {
  const params = new URLSearchParams()
  for (const key of KEYS) {
    filters[key].forEach((v) => params.append(key, v))
  }
  return params
}

export function toggle(list: string[], code: string): string[] {
  return list.includes(code) ? list.filter((c) => c !== code) : [...list, code]
}

export const hasFilters = (f: RecipeFilters) => KEYS.some((k) => f[k].length > 0)
