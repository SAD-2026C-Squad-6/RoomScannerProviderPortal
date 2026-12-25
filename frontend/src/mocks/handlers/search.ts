import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { SearchPage } from '@/shared/contract'
import { matchesSearch } from '@/utils/search'

import { searchProviders } from '../data/seed'
import { apiError, invalidPaging, latency, paginate, requireAuth, serviceDown } from '../respond'

/** Full-text term plus filters; amenities match any of those asked for (OR), as the contract says. */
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

    const term = query.get('term')?.trim() ?? ''
    const amenities = query.getAll('amenities')
    const matching = searchProviders.filter(
      (provider) =>
        (!query.get('cityId') || provider.cityId === query.get('cityId')) &&
        (!query.get('providerType') || provider.type === query.get('providerType')) &&
        (!query.get('roomType') || provider.roomTypes.includes(query.get('roomType') as never)) &&
        (amenities.length === 0 || amenities.some((code) => provider.amenities.includes(code as never))) &&
        (!term || matchesSearch(term, provider.text)),
    )
    const page = paginate(matching, url)
    if (!page) return invalidPaging()
    const body: SearchPage = { providers: page.items.map(({ cityId: _cityId, text: _text, ...provider }) => provider), nextCursor: page.nextCursor }
    return HttpResponse.json(body)
  }),
]
