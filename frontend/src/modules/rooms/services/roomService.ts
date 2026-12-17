import { endpoints, paging } from '@/config/endpoints'
import { http, type CursorPage } from '@/shared/http'

import { toRoom } from './mappers'
import type { ListingRoomDto, Room, RoomDetailDto, RoomPage, RoomStatus } from './types'

export interface RoomListQuery {
  branchId?: string | null
  status?: RoomStatus | null
  cursor?: string | null
  limit?: number
}

/** GET /catalogue/rooms: one cursor page of the provider's rooms (archived rooms are a separate list). */
export async function listRooms(query: RoomListQuery = {}, signal?: AbortSignal): Promise<RoomPage> {
  const page = await http.get<CursorPage<ListingRoomDto>>(endpoints.catalogue.rooms, {
    query: {
      branchId: query.branchId,
      status: query.status,
      cursor: query.cursor,
      limit: Math.min(query.limit ?? paging.defaultLimit, paging.maxLimit),
    },
    signal,
  })
  return { rooms: (page.items ?? []).map(toRoom), nextCursor: page.nextCursor ?? null }
}

/** GET /catalogue/rooms/{roomId}: the room plus Booking's sellable snapshot. */
export async function getRoom(roomId: string, signal?: AbortSignal): Promise<Room> {
  return toRoom(await http.get<RoomDetailDto>(endpoints.catalogue.room(roomId), { signal }))
}

/**
 * PATCH /catalogue/rooms/{roomId} with the whole amenity set (it replaces the old one) and the
 * version last read. Never resent automatically: a stale version answers 409 VERSION_CONFLICT.
 */
export async function updateRoomAmenities(roomId: string, amenities: readonly string[], version: number): Promise<Room> {
  return toRoom(await http.patch<ListingRoomDto>(endpoints.catalogue.room(roomId), { amenities: [...amenities], version }))
}
