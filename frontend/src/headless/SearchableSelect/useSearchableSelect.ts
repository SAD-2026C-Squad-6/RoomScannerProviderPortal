import { useMemo, useState } from 'react'

import { matchesSearch, normalizeSearchText } from '@/utils/search'

import type { SearchableOption } from './types'

/**
 * Query state and filtering for a searchable select. Matching ignores case and accents and looks
 * at the label, the description and extra keywords, so "viet" and "+84" both find Vietnam.
 * Labels that start with the typed text come first, because Enter picks the first match: "da n"
 * is Da Nang, not Darwin.
 */
export function useSearchableSelect<V>(options: readonly SearchableOption<V>[], maxResults = 100) {
  const [query, setQuery] = useState('')

  const matches = useMemo(() => {
    const typed = normalizeSearchText(query)
    if (!typed) return options.slice(0, maxResults)
    const found = options.filter((option) => matchesSearch(query, option.label, option.description, option.keywords))
    const startsWithTyped = (option: SearchableOption<V>) => normalizeSearchText(option.label).startsWith(typed)
    return [...found.filter(startsWithTyped), ...found.filter((option) => !startsWithTyped(option))].slice(0, maxResults)
  }, [options, query, maxResults])

  const labelOf = (value: V | null) => (value === null ? '' : (options.find((option) => Object.is(option.value, value))?.label ?? ''))

  return { query, setQuery, matches, labelOf }
}
