import { Link } from 'react-router-dom'
import { usePopular, useRecipeList } from '../api/hooks'
import { RecipeGrid } from '../components/RecipeCard'
import { ErrorMessage, Loading } from '../components/Status'
import { NO_FILTERS } from '../filters'

export function HomePage() {
  const popular = usePopular('week', 8)
  const newest = useRecipeList(NO_FILTERS, 8)
  const newestItems = newest.data?.pages[0]?.items ?? []

  return (
    <>
      <section className="hero">
        <h1>Find something to cook</h1>
        <p>Browse by cuisine, diet or main ingredient. No account needed.</p>
        <Link to="/recipes" className="button">
          Browse all recipes
        </Link>
      </section>

      <section aria-labelledby="popular-heading">
        <h2 id="popular-heading">Popular this week</h2>
        {popular.isPending && <Loading />}
        {popular.isError && <ErrorMessage onRetry={() => popular.refetch()} />}
        {popular.data && popular.data.length > 0 && <RecipeGrid recipes={popular.data} />}
        {popular.data && popular.data.length === 0 && (
          <p className="status">Nothing has been viewed this week yet. Open a few recipes and they will appear here.</p>
        )}
      </section>

      <section aria-labelledby="new-heading">
        <h2 id="new-heading">Newest recipes</h2>
        {newest.isPending && <Loading />}
        {newest.isError && <ErrorMessage onRetry={() => newest.refetch()} />}
        {newestItems.length > 0 && <RecipeGrid recipes={newestItems} />}
        <p>
          <Link to="/recipes">See all →</Link>
        </p>
      </section>
    </>
  )
}
