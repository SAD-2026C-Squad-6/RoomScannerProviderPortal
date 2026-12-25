import { useMemo, useState } from 'react'

import { matchesSearch } from '@/utils/search'

import type { SearchableOption } from './types'

/**
 * Query state and filtering for a searchable select. Matching ignores case and accents and looks
 * at the label, the description and extra keywords, so "viet" and "+84" both find Vietnam.
 */
export function useSearchableSelect<V>(options: readonly SearchableOption<V>[], maxResults = 100) {
  const [query, setQuery] = useState('')

  const matches = useMemo(() => {
    const found = query.trim() ? options.filter((option) => matchesSearch(query, option.label, option.description, option.keywords)) : options
    return found.slice(0, maxResults)
  }, [options, query, maxResults])

  const labelOf = (value: V | null) => (value === null ? '' : (options.find((option) => Object.is(option.value, value))?.label ?? ''))

  return { query, setQuery, matches, labelOf }
}
