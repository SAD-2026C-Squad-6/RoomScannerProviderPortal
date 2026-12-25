import type { BookingFilters, BookingView } from './types'

/** Tab order; Waiting comes first because the newest requests need an answer (PP-ROOM-M02). */
export const bookingViews: readonly BookingView[] = ['waiting', 'upcoming', 'past', 'cancelled', 'archived']

const isView = (value: string | null): value is BookingView => bookingViews.includes(value as BookingView)

/** URL keys: view, branch, q. Unknown values fall back to the defaults. */
export function bookingFiltersFromParams(params: URLSearchParams): BookingFilters {
  const view = params.get('view')
  return {
    view: isView(view) ? view : 'waiting',
    branchId: params.get('branch') || undefined,
    term: params.get('q')?.trim() || undefined,
  }
}

export function bookingFiltersToParams(filters: BookingFilters): URLSearchParams {
  const params = new URLSearchParams()
  if (filters.view !== 'waiting') params.set('view', filters.view)
  if (filters.branchId) params.set('branch', filters.branchId)
  if (filters.term) params.set('q', filters.term)
  return params
}
