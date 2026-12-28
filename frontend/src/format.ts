import type { IngredientLine } from './api/types'

/** "45 min", "1 h 20 min". Null when unknown or zero. */
export function formatMinutes(total: number | null | undefined): string | null {
  if (!total || total <= 0) return null
  const hours = Math.floor(total / 60)
  const minutes = total % 60
  if (hours === 0) return `${minutes} min`
  return minutes === 0 ? `${hours} h` : `${hours} h ${minutes} min`
}

/** Total of prep and cook time, when at least one is known. */
export function totalMinutes(prep: number | null, cook: number | null): number | null {
  return prep == null && cook == null ? null : (prep ?? 0) + (cook ?? 0)
}

/** The amount as the source wrote it; it is always kept, unlike the parsed number. */
export function ingredientAmount(line: IngredientLine): string {
  return (line.measureText ?? '').trim()
}

/** Splits instructions into paragraphs on blank or single line breaks. */
export function instructionSteps(text: string): string[] {
  return text
    .split(/\n+/)
    .map((s) => s.trim())
    .filter(Boolean)
}
