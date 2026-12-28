import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { api } from './client'
import type { PopularWindow, RecipeFilters } from './types'

export const useLookups = () =>
  useQuery({ queryKey: ['lookups'], queryFn: api.lookups, staleTime: 5 * 60_000 })

export const usePopular = (window: PopularWindow, limit = 8) =>
  useQuery({ queryKey: ['popular', window, limit], queryFn: () => api.popular(window, limit) })

export const useRecipe = (slug: string) =>
  useQuery({ queryKey: ['recipe', slug], queryFn: () => api.recipe(slug), retry: false })

/** Newest-first list that loads page after page using the backend's cursor. */
export const useRecipeList = (filters: RecipeFilters, limit = 24) =>
  useInfiniteQuery({
    queryKey: ['recipes', filters, limit],
    queryFn: ({ pageParam }) => api.recipes(filters, pageParam, limit),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  })
