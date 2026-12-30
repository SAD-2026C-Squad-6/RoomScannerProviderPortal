import { http, HttpResponse } from 'msw'

import { amenityLabels, roomTypeLabels } from '@/config/reference'
import { endpoints } from '@/config/endpoints'
import type { SearchPage, SearchRoomSummary } from '@/shared/contract'
import { matchesSearch } from '@/utils/search'

import { ratingComments, ratingStatistics, type MockRoom } from '../data/seed'
import { db, hostCategory } from '../db'
import { apiError, invalidPaging, latency, paginate, requireAuth, serviceDown } from '../respond'

function toSummary({ roomId, name, roomType, sellable }: MockRoom): SearchRoomSummary {
  return sellable
    ? { roomId, name, roomType, quantityAvailable: sellable.baseQuantity, pricePerNight: sellable.pricePerNight }
    : { roomId, name, roomType, quantityAvailable: null, pricePerNight: null, availabilityStatus: 'CHECK_AVAILABILITY' }
}

/**
 * Only the signed-in host's rooms on sale, like the Catalogue. City, category and guests narrow the rooms; of the
 * keyword, room type and amenities, one match is enough (OR). A page counts rooms, and each one names the host again.
 */
export const searchHandlers = [
  http.get(endpoints.search, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('search')
    if (blocked) return blocked
    const url = new URL(request.url)
    const query = url.searchParams
    const checkIn = query.get('checkIn')
    const checkOut = query.get('checkOut')
    if ((checkIn && !checkOut) || (!checkIn && checkOut) || (checkIn && checkOut && checkOut <= checkIn))
      return apiError(400, 'INVALID_REQUEST', 'Check-out must be after check-in.', [{ field: 'checkOut', issue: 'Must be after check-in.' }])
    const guests = query.get('guests')
    if (guests && !(Number.isInteger(Number(guests)) && Number(guests) >= 1)) return apiError(400, 'INVALID_REQUEST', 'Guests must be 1 or more.', [{ field: 'guests', issue: 'At least 1.' }])

    const { companyName, logoUrl, providerType } = db.profile
    const category = hostCategory()
    const cityId = query.get('cityId')
    const term = query.get('term')?.trim()
    const roomType = query.get('roomType')
    const amenities = query.getAll('amenities')
    const cityOf = (room: MockRoom) => db.branches.find((branch) => branch.branchId === room.branchId)?.cityId
    const fits = (room: MockRoom) =>
      (!term && !roomType && amenities.length === 0) ||
      room.roomType === roomType ||
      room.amenities.some((code) => amenities.includes(code)) ||
      (Boolean(term) && matchesSearch(term!, companyName, category, roomTypeLabels[room.roomType], ...room.amenities.map((code) => amenityLabels[code])))
    const matching = db.rooms.filter(
      (room) =>
        providerType !== null && // a host without a type of place isn't in search yet
        room.status === 'ACTIVE' &&
        (!cityId || cityOf(room) === cityId) &&
        (!query.get('providerType') || category === query.get('providerType')) &&
        room.capacity >= Number(guests ?? 1) &&
        fits(room),
    )
    const page = paginate(matching, url)
    if (!page) return invalidPaging()
    const body: SearchPage = {
      providers:
        page.items.length === 0
          ? []
          : [
              {
                providerId: db.profile.id,
                name: companyName,
                logoUrl,
                type: category,
                amenities: [...new Set(page.items.flatMap((room) => room.amenities))],
                roomTypes: [...new Set(page.items.map((room) => room.roomType))],
                roomSummaries: page.items.map(toSummary),
                rating: { overall: ratingStatistics.overall!, comments: ratingComments.slice(0, 20) },
              },
            ],
      nextCursor: page.nextCursor,
    }
    return HttpResponse.json(body)
  }),
]
