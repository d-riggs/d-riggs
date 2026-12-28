import { useSearchParams } from 'react-router-dom'
import { useRecipeList } from '../api/hooks'
import type { RecipeFilters } from '../api/types'
import { FilterBar } from '../components/FilterBar'
import { RecipeGrid } from '../components/RecipeCard'
import { ErrorMessage, Loading } from '../components/Status'
import { filtersFromParams, filtersToParams } from '../filters'

export function RecipesPage() {
  const [params, setParams] = useSearchParams()
  const filters = filtersFromParams(params)
  const list = useRecipeList(filters)
  const recipes = list.data?.pages.flatMap((p) => p.items) ?? []

  const change = (next: RecipeFilters) => setParams(filtersToParams(next))

  return (
    <>
      <h1>Browse recipes</h1>
      <FilterBar filters={filters} onChange={change} />

      {list.isPending && <Loading />}
      {list.isError && <ErrorMessage onRetry={() => list.refetch()} />}
      {list.data && recipes.length === 0 && <p className="status">No recipes match these filters. Try removing one.</p>}
      {recipes.length > 0 && <RecipeGrid recipes={recipes} />}

      {list.hasNextPage && (
        <p className="center">
          <button type="button" onClick={() => list.fetchNextPage()} disabled={list.isFetchingNextPage}>
            {list.isFetchingNextPage ? 'Loading…' : 'Load more'}
          </button>
        </p>
      )}
    </>
  )
}
