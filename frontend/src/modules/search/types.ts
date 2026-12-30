/** The search module's own model. Hooks and UI see these, never the wire DTOs. */
import type { Review } from '@/modules/ratings'
import type { Amenity, Money, ProviderCategory, RoomType } from '@/modules/rooms'

/** What a search asks for (PP-SEARCH-S01, M01). Empty fields don't filter. */
export interface SearchFilters {
  cityId?: string
  /** Full-text keyword: provider name, category, room type, amenities. */
  term?: string
  category?: ProviderCategory
  roomType?: RoomType
  /** Any of these (OR). */
  amenities: Amenity[]
  /** YYYY-MM-DD. */
  checkIn?: string
  checkOut?: string
  guests?: number
}

/** One matching room: units free and price, or "ask" when stock isn't known. */
export interface SearchRoomSummary {
  roomId: string
  name: string
  type: RoomType
  /** Null when availability has to be checked. */
  available: number | null
  pricePerNight: Money | null
}

/** Overall rating and newest comments from the Customer Portal, or unavailable when it didn't answer in time. */
export type SearchRating = { average: number | null; count: number; comments: Review[] } | 'unavailable'

/** The host as guests see them in search, with the matching rooms: no private data (PP-SEARCH-S02). */
export interface SearchResult {
  providerId: string
  name: string
  logoUrl: string | null
  category: ProviderCategory
  amenities: Amenity[]
  roomTypes: RoomType[]
  rooms: SearchRoomSummary[]
  rating: SearchRating
}

export interface SearchResultPage {
  items: SearchResult[]
  nextCursor: string | null
}
