import { describe, expect, it } from 'vitest'
import { buildQuery } from '../api/client'
import { filtersFromParams, filtersToParams, hasFilters, NO_FILTERS, toggle } from '../filters'
import { formatMinutes, instructionSteps, totalMinutes } from '../format'

describe('buildQuery', () => {
  it('repeats array values and skips empty ones', () => {
    expect(buildQuery({ cuisine: ['italian', 'greek'], cursor: undefined, limit: 24, tag: [] }))
      .toBe('?cuisine=italian&cuisine=greek&limit=24')
  })
  it('is empty when there is nothing to send', () => {
    expect(buildQuery({ cursor: undefined })).toBe('')
  })
  it('encodes special characters', () => {
    expect(buildQuery({ cursor: 'a b&c' })).toBe('?cursor=a+b%26c')
  })
})

describe('filters in the URL', () => {
  it('reads repeated and comma-separated values, lower-cased and de-duplicated', () => {
    const f = filtersFromParams(new URLSearchParams('cuisine=Italian,greek&cuisine=italian&diet=vegan'))
    expect(f).toEqual({ cuisine: ['italian', 'greek'], protein: [], diet: ['vegan'], tag: [] })
  })
  it('round-trips', () => {
    const f = { ...NO_FILTERS, cuisine: ['italian'], diet: ['vegan', 'gluten-free'] }
    expect(filtersFromParams(filtersToParams(f))).toEqual(f)
  })
  it('toggles a code on and off', () => {
    expect(toggle(['a'], 'b')).toEqual(['a', 'b'])
    expect(toggle(['a', 'b'], 'a')).toEqual(['b'])
  })
  it('knows when nothing is selected', () => {
    expect(hasFilters(NO_FILTERS)).toBe(false)
    expect(hasFilters({ ...NO_FILTERS, tag: ['x'] })).toBe(true)
  })
})

describe('format', () => {
  it('formats minutes', () => {
    expect(formatMinutes(45)).toBe('45 min')
    expect(formatMinutes(60)).toBe('1 h')
    expect(formatMinutes(80)).toBe('1 h 20 min')
    expect(formatMinutes(null)).toBeNull()
    expect(formatMinutes(0)).toBeNull()
  })
  it('totals prep and cook, unknown only when both are unknown', () => {
    expect(totalMinutes(10, 20)).toBe(30)
    expect(totalMinutes(null, 20)).toBe(20)
    expect(totalMinutes(null, null)).toBeNull()
  })
  it('splits instructions into steps', () => {
    expect(instructionSteps('One.\n\n Two. \nThree.')).toEqual(['One.', 'Two.', 'Three.'])
  })
})
