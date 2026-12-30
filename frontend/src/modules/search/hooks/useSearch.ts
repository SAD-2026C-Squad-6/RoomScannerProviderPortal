import { useCursorList } from '@/shared/hooks'

import { searchService } from '../services'
import type { SearchFilters, SearchResult } from '../types'

const unique = <T>(values: T[]): T[] => [...new Set(values)]

/** Every page names the same host again, with the next rooms: together they are one result. Null when no room matches. */
function joinPages(pages: SearchResult[]): SearchResult | null {
  const [first] = pages
  if (!first) return null
  return {
    ...first,
    amenities: unique(pages.flatMap((page) => page.amenities)),
    roomTypes: unique(pages.flatMap((page) => page.roomTypes)),
    rooms: pages.flatMap((page) => page.rooms),
  }
}

/** The host and their rooms matching the filters, loaded a page at a time as the list scrolls (PP-SEARCH-M02). */
export function useSearch(filters: SearchFilters) {
  const { items, ...list } = useCursorList<SearchResult>(['search', filters], (cursor, signal) => searchService.search(filters, { cursor, signal }), { subject: 'search' })
  return { ...list, result: joinPages(items) }
}
