/** Catalogue room calls. The only rooms code that knows room URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import type { CreateRoomRequest, ListingRoom, ListingRoomImages, ListingRoomPage } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { http } from '@/shared/http'

import type { NewRoom, Room, RoomPage, RoomPhoto } from '../types'
import { toRoom, toRoomPhotos } from './mappers'

const ROOM_PAGE_SIZE = 20

/** Wire field → AddRoomForm field. */
const createRejections: RejectionRules = {
  fieldNames: { roomType: 'type', 'sellable.nightlyRate': 'price', 'sellable.baseQuantity': 'units', 'sellable.packageId': 'request' },
}

export interface RoomPhotos {
  photos: RoomPhoto[]
  version: number
}

const toRoomPhotosResult = (dto: ListingRoomImages): RoomPhotos => ({ photos: toRoomPhotos(dto.images), version: dto.version })

export const roomService = {
  /** A page of rooms, optionally for one branch (PP-ROOM-S03). */
  async listRooms(options: { branchId?: string; cursor?: string; signal?: AbortSignal } = {}): Promise<RoomPage> {
    const query: Record<string, string | number> = { limit: ROOM_PAGE_SIZE }
    if (options.branchId) query.branchId = options.branchId
    if (options.cursor) query.cursor = options.cursor
    const page = await http.get<ListingRoomPage>(endpoints.catalogue.rooms, { query, signal: options.signal })
    return { items: page.items.map(toRoom), nextCursor: page.nextCursor }
  },

  /**
   * Saves the room; Booking then accepts or refuses its price and units, so it starts as
   * "setting-up" (PP-ROOM-S02). Not safe to repeat: a retry could add a second room.
   */
  async createRoom(room: NewRoom): Promise<Room> {
    const body: CreateRoomRequest = {
      name: room.name,
      roomType: room.type,
      capacity: room.capacity,
      amenities: room.amenities,
      sellable: { nightlyRate: room.nightlyRate, baseQuantity: room.units },
    }
    try {
      return toRoom(await http.post<ListingRoom>(endpoints.catalogue.branchRooms(room.branchId), body))
    } catch (error) {
      throw toFormRejection(error, createRejections)
    }
  },

  async getRoom(roomId: string, signal?: AbortSignal): Promise<Room> {
    return toRoom(await http.get<ListingRoom>(endpoints.catalogue.room(roomId), { signal }))
  },

  /**
   * Re-reads a new room until Booking has answered (on sale or refused), as the contract asks
   * (no operation IDs). Resolves the last read, still "setting-up" if time ran out.
   */
  async waitUntilSettled(roomId: string, { signal, intervalMs = 1000, timeoutMs = 30_000 }: { signal?: AbortSignal; intervalMs?: number; timeoutMs?: number } = {}): Promise<Room> {
    const deadline = Date.now() + timeoutMs
    for (;;) {
      const room = await roomService.getRoom(roomId, signal)
      if (room.status !== 'setting-up' || Date.now() + intervalMs > deadline) return room
      await new Promise<void>((resolve, reject) => {
        const timer = setTimeout(resolve, intervalMs)
        signal?.addEventListener('abort', () => {
          clearTimeout(timer)
          reject(signal.reason)
        })
      })
    }
  },

  /** One JPEG or PNG, up to 5 MB, 10 per room (PP-ROOM-S05). Only rooms on sale take photos. */
  async addPhoto(roomId: string, file: File): Promise<RoomPhotos> {
    const form = new FormData()
    form.append('file', file)
    return toRoomPhotosResult(await http.post<ListingRoomImages>(endpoints.catalogue.roomImages(roomId), form))
  },
}
