/** Search calls. The only search code that knows the URL and DTOs. */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { SearchPage, SearchProvider, SearchRoomSummary as SearchRoomSummaryDto } from '@/shared/contract'
import { http } from '@/shared/http'

import type { SearchFilters, SearchRating, SearchResult, SearchResultPage, SearchRoomSummary } from '../types'

const PAGE_SIZE = 20

function toRoomSummary(dto: SearchRoomSummaryDto): SearchRoomSummary {
  return { roomId: dto.roomId, name: dto.name, type: dto.roomType, available: dto.quantityAvailable, pricePerNight: dto.pricePerNight ? { ...dto.pricePerNight } : null }
}

function toRating(dto: SearchProvider['rating']): SearchRating {
  if (!('overall' in dto)) return 'unavailable'
  return {
    average: dto.overall.average,
    count: dto.overall.count,
    comments: dto.comments.map((comment) => ({ id: comment.reviewId, stars: comment.overallStars, text: comment.comment, createdAt: comment.createdAt })),
  }
}

export function toSearchResult(dto: SearchProvider): SearchResult {
  return {
    providerId: dto.providerId,
    name: dto.name,
    logoUrl: dto.logoUrl,
    category: dto.type,
    amenities: [...dto.amenities],
    roomTypes: [...dto.roomTypes],
    rooms: dto.roomSummaries.map(toRoomSummary),
    rating: toRating(dto.rating),
  }
}

/** Filters as query parameters; amenities repeat (amenities=A&amenities=B). */
function toQuery(filters: SearchFilters, cursor?: string): Record<string, string | number | string[]> {
  const query: Record<string, string | number | string[]> = { limit: PAGE_SIZE }
  if (filters.cityId) query.cityId = filters.cityId
  if (filters.term?.trim()) query.term = filters.term.trim()
  if (filters.category) query.providerType = filters.category
  if (filters.roomType) query.roomType = filters.roomType
  if (filters.amenities.length > 0) query.amenities = filters.amenities
  if (filters.checkIn && filters.checkOut) {
    query.checkIn = filters.checkIn
    query.checkOut = filters.checkOut
  }
  if (filters.guests) query.guests = filters.guests
  if (cursor) query.cursor = cursor
  return query
}

export const searchService = {
  /** One page of the host's rooms on sale that match the filters, best match first (PP-SEARCH-S02, M02). A page counts rooms. */
  async search(filters: SearchFilters, { cursor, signal }: { cursor?: string; signal?: AbortSignal } = {}): Promise<SearchResultPage> {
    const page = await http.get<SearchPage>(endpoints.search, { query: toQuery(filters, cursor), signal, ...requestPolicies.search })
    return { items: page.providers.map(toSearchResult), nextCursor: page.nextCursor }
  },
}
