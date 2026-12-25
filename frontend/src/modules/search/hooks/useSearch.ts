import { useCursorList } from '@/shared/hooks'

import { searchService } from '../services'
import type { SearchFilters, SearchResult } from '../types'

/** Providers matching the filters, loaded a page at a time as the list scrolls (PP-SEARCH-M02). */
export function useSearch(filters: SearchFilters) {
  return useCursorList<SearchResult>(['search', filters], (cursor, signal) => searchService.search(filters, { cursor, signal }), { subject: 'search' })
}
