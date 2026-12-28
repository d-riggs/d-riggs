import type { LookupItem, RecipeFilters } from '../api/types'
import { useLookups } from '../api/hooks'
import { hasFilters, NO_FILTERS, toggle } from '../filters'

interface Props {
  filters: RecipeFilters
  onChange: (next: RecipeFilters) => void
}

function ChipGroup({ title, items, selected, onToggle }: {
  title: string
  items: LookupItem[]
  selected: string[]
  onToggle: (code: string) => void
}) {
  // a value nobody uses would only produce an empty result, so it is not offered (unless already selected)
  const shown = items.filter((i) => i.recipeCount > 0 || selected.includes(i.code))
  if (shown.length === 0) return null
  return (
    <fieldset className="filter-group">
      <legend>{title}</legend>
      <div className="chips">
        {shown.map((i) => (
          <button
            key={i.code}
            type="button"
            className={`chip chip-button ${selected.includes(i.code) ? 'chip-on' : ''}`}
            aria-pressed={selected.includes(i.code)}
            onClick={() => onToggle(i.code)}
          >
            {i.name} <span className="count">{i.recipeCount}</span>
          </button>
        ))}
      </div>
    </fieldset>
  )
}

export function FilterBar({ filters, onChange }: Props) {
  const { data: lookups, isError } = useLookups()
  if (isError) return null
  if (!lookups) return <p className="status">Loading filters…</p>

  const set = (key: keyof RecipeFilters) => (code: string) => onChange({ ...filters, [key]: toggle(filters[key], code) })
  const unselectedCuisines = lookups.cuisines.filter((c) => c.recipeCount > 0 && !filters.cuisine.includes(c.code))

  return (
    <section className="filters" aria-label="Filter recipes">
      <ChipGroup title="Diet" items={lookups.diets} selected={filters.diet} onToggle={set('diet')} />
      <ChipGroup title="Protein" items={lookups.proteins} selected={filters.protein} onToggle={set('protein')} />

      <fieldset className="filter-group">
        <legend>Cuisine</legend>
        <div className="chips">
          {filters.cuisine.map((code) => (
            <button key={code} type="button" className="chip chip-button chip-on" aria-pressed="true" onClick={() => set('cuisine')(code)}>
              {lookups.cuisines.find((c) => c.code === code)?.name ?? code} ×
            </button>
          ))}
          <select
            aria-label="Add a cuisine"
            value=""
            onChange={(e) => e.target.value && set('cuisine')(e.target.value)}
          >
            <option value="">Add a cuisine…</option>
            {unselectedCuisines.map((c) => (
              <option key={c.code} value={c.code}>
                {c.name} ({c.recipeCount})
              </option>
            ))}
          </select>
        </div>
      </fieldset>

      {hasFilters(filters) && (
        <button type="button" className="link-button" onClick={() => onChange(NO_FILTERS)}>
          Clear all filters
        </button>
      )}
    </section>
  )
}
