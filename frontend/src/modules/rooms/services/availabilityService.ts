import { endpoints } from '@/config/endpoints'
import { http } from '@/shared/http'
import type { IsoDate } from '@/utils/dates'

import type { RoomAvailability, RoomAvailabilityDto } from './types'

/**
 * GET the remaining quantity per night for [from, to). The path is the Booking proposal in
 * context.md §10.2 (not in a published contract yet), so callers must handle a 404 gracefully.
 */
export async function getRoomAvailability(roomId: string, from: IsoDate, to: IsoDate, signal?: AbortSignal): Promise<RoomAvailability> {
  const dto = await http.get<RoomAvailabilityDto>(endpoints.booking.roomAvailability(roomId), { query: { from, to }, signal })
  const nights: RoomAvailability['nights'] = {}
  for (const night of dto.nights ?? []) {
    nights[night.date] = { available: Math.max(0, night.available), total: Math.max(0, night.total) }
  }
  return { from: dto.from ?? from, to: dto.to ?? to, nights }
}
