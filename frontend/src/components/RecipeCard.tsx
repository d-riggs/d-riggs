import { Link } from 'react-router-dom'
import type { RecipeSummary } from '../api/types'
import { formatMinutes, totalMinutes } from '../format'
import { AiBadge } from './Badges'

export function RecipeCard({ recipe }: { recipe: RecipeSummary }) {
  const time = formatMinutes(totalMinutes(recipe.prepMinutes, recipe.cookMinutes))
  const meta = [recipe.cuisines[0]?.name, recipe.proteins[0]?.name, time].filter(Boolean)
  return (
    <article className="card">
      <Link to={`/recipes/${recipe.slug}`} className="card-link">
        {recipe.imageUrl ? (
          <img src={recipe.imageUrl} alt="" loading="lazy" className="card-image" referrerPolicy="no-referrer" />
        ) : (
          <div className="card-image card-image-empty" aria-hidden="true" />
        )}
        <div className="card-body">
          <h3 className="card-title">{recipe.title}</h3>
          {meta.length > 0 && <p className="card-meta">{meta.join(' · ')}</p>}
          <div className="card-badges">
            <AiBadge source={recipe.source} />
            {recipe.diets.slice(0, 2).map((d) => (
              <span key={d.code} className="badge badge-diet">
                {d.name}
              </span>
            ))}
          </div>
        </div>
      </Link>
    </article>
  )
}

export function RecipeGrid({ recipes }: { recipes: RecipeSummary[] }) {
  return (
    <div className="grid">
      {recipes.map((r) => (
        <RecipeCard key={r.slug} recipe={r} />
      ))}
    </div>
  )
}
