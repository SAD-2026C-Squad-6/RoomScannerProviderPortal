/** Search filters in the URL, so a search can be bookmarked, shared and survives a reload. */
import type { Amenity, ProviderCategory, RoomType } from '@/modules/rooms'

import type { SearchFilters } from './types'

const ROOM_TYPES: readonly RoomType[] = ['BUNK', 'SINGLE_TWIN', 'DOUBLE']
const AMENITIES: readonly Amenity[] = ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED']
const CATEGORIES: readonly ProviderCategory[] = ['Resort', 'Hotel', 'Motel/Hostel', 'Homestay']
const DATE = /^\d{4}-\d{2}-\d{2}$/

const pick = <T extends string>(value: string | null, allowed: readonly T[]): T | undefined => (allowed.includes(value as T) ? (value as T) : undefined)

/** Unknown or malformed values are dropped rather than sent. */
export function filtersFromParams(params: URLSearchParams): SearchFilters {
  const guests = Number(params.get('guests'))
  const checkIn = params.get('checkIn') ?? ''
  const checkOut = params.get('checkOut') ?? ''
  const dates = DATE.test(checkIn) && DATE.test(checkOut) && checkOut > checkIn
  return {
    cityId: params.get('city') || undefined,
    term: params.get('q')?.trim() || undefined,
    category: pick(params.get('category'), CATEGORIES),
    roomType: pick(params.get('roomType'), ROOM_TYPES),
    amenities: params.getAll('amenity').filter((code): code is Amenity => AMENITIES.includes(code as Amenity)),
    checkIn: dates ? checkIn : undefined,
    checkOut: dates ? checkOut : undefined,
    guests: Number.isInteger(guests) && guests >= 1 ? guests : undefined,
  }
}

export function filtersToParams(filters: SearchFilters): URLSearchParams {
  const params = new URLSearchParams()
  if (filters.term) params.set('q', filters.term)
  if (filters.cityId) params.set('city', filters.cityId)
  if (filters.category) params.set('category', filters.category)
  if (filters.roomType) params.set('roomType', filters.roomType)
  filters.amenities.forEach((code) => params.append('amenity', code))
  if (filters.checkIn && filters.checkOut) {
    params.set('checkIn', filters.checkIn)
    params.set('checkOut', filters.checkOut)
  }
  if (filters.guests) params.set('guests', String(filters.guests))
  return params
}
