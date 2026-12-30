import { useForm } from '@/headless'
import type { Amenity, ProviderCategory, RoomType } from '@/modules/rooms'
import { daysBetween, todayIso } from '@/utils/dates'

import type { SearchFilters } from '../types'

/** The Catalogue refuses longer stays. */
const MAX_NIGHTS = 30

export interface SearchFilterValues {
  term: string
  cityId: string | null
  category: ProviderCategory | 'any'
  roomType: RoomType | 'any'
  amenities: Amenity[]
  checkIn: string
  checkOut: string
  guests: string
}

const toValues = (filters: SearchFilters): SearchFilterValues => ({
  term: filters.term ?? '',
  cityId: filters.cityId ?? null,
  category: filters.category ?? 'any',
  roomType: filters.roomType ?? 'any',
  amenities: [...filters.amenities],
  checkIn: filters.checkIn ?? '',
  checkOut: filters.checkOut ?? '',
  guests: filters.guests ? String(filters.guests) : '',
})

/** The search form: edits stay local until Search applies them. */
export function useSearchFiltersForm(filters: SearchFilters, onApply: (filters: SearchFilters) => void) {
  const form = useForm<SearchFilterValues>({
    initialValues: toValues(filters),
    idPrefix: 'search',
    validators: {
      checkIn: (value, values) => {
        if (!value) return values.checkOut ? 'Add the check-in date too.' : null
        return value < todayIso() ? 'Check-in can’t be in the past.' : null
      },
      checkOut: (value, values) => {
        if (!value && values.checkIn) return 'Add the check-out date too.'
        if (!value || !values.checkIn) return null
        if (value <= values.checkIn) return 'Check-out must be after check-in.'
        return daysBetween(values.checkIn, value) > MAX_NIGHTS ? `A stay is at most ${MAX_NIGHTS} nights.` : null
      },
      guests: (value) => (!value.trim() || (/^\d+$/.test(value.trim()) && Number(value) >= 1) ? null : 'At least 1 guest.'),
    },
    onSubmit: (values) =>
      onApply({
        term: values.term.trim() || undefined,
        cityId: values.cityId ?? undefined,
        category: values.category === 'any' ? undefined : values.category,
        roomType: values.roomType === 'any' ? undefined : values.roomType,
        amenities: values.amenities,
        checkIn: values.checkIn || undefined,
        checkOut: values.checkOut || undefined,
        guests: values.guests.trim() ? Number(values.guests) : undefined,
      }),
  })
  return {
    form,
    clear: () => {
      form.reset(toValues({ amenities: [] }))
      onApply({ amenities: [] })
    },
  }
}
