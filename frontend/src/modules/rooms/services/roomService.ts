/** Catalogue room calls. The only rooms code that knows room URLs and DTOs. */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { ArchivedRoom as ArchivedRoomDto, ArchivedRoomPage as ArchivedRoomPageDto, CreateRoomRequest, ListingRoom, ListingRoomImages, ListingRoomPage, PatchRoomRequest, ReorderImagesRequest, RoomDetail } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { ApiError, ApiErrorCode, http, isApiError } from '@/shared/http'
import { makeRequestKey } from '@/utils/requestKey'

import { PhotoRejection, RoomConflict, type PhotoRejectionReason } from '../errors'
import type { ArchivedRoom, ArchivedRoomPage, NewRoom, Room, RoomChanges, RoomDetails, RoomPage, RoomPhoto } from '../types'
import { toArchivedRoom, toRoom, toRoomDetails, toRoomPhotos } from './mappers'

const ROOM_PAGE_SIZE = 20

/** Wire field → AddRoomForm field. Catalogue names a refused field by its path in the request body. */
const createRejections: RejectionRules = {
  fieldNames: {
    roomType: 'type',
    'sellable.nightlyRate.amount': 'price',
    'sellable.nightlyRate.currency': 'price', // the form has no currency field, so show it under the price
    'sellable.baseQuantity': 'units',
  },
  // The key was used with other details: an earlier try, whose reply got lost, did save the room
  codes: { VERSION_CONFLICT: { message: 'This room was already saved with the details you entered first. Reload the page to see it.' } },
}

/** Archiving finishes in Booking: done at once, or pending while Booking closes the room. */
export type ArchiveResult = { kind: 'archived'; room: ArchivedRoom } | { kind: 'pending'; room: Room }

export interface RoomPhotos {
  photos: RoomPhoto[]
  version: number
}

const updateRejections: RejectionRules = { fieldNames: { roomType: 'type' } }

/** Version conflicts become RoomConflict; field problems a FormRejection; the rest pass through. */
function toRoomChangeError(error: unknown, rules: RejectionRules = {}): unknown {
  if (isApiError(error) && error.isVersionConflict) return new RoomConflict({ cause: error })
  return toFormRejection(error, rules)
}

function photoReason(error: unknown): PhotoRejectionReason | null {
  if (!isApiError(error) || error.kind !== 'http') return null
  if (error.status === 415 || error.code === ApiErrorCode.UNSUPPORTED_FILE) return 'type'
  if (error.status === 413 || error.code === ApiErrorCode.FILE_TOO_LARGE) return 'size'
  if (error.code === ApiErrorCode.IMAGE_LIMIT_REACHED || error.code === ApiErrorCode.LIMIT_REACHED) return 'count'
  if (error.isVersionConflict) return 'not-on-sale' // an upload sends no version, so this is about the room's status
  return null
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
   * "setting-up" (PP-ROOM-S02). Repeating it with the same key adds the room only once.
   */
  async createRoom(room: NewRoom, createKey: string): Promise<Room> {
    const body: CreateRoomRequest = {
      name: room.name,
      roomType: room.type,
      capacity: room.capacity,
      amenities: room.amenities,
      sellable: { nightlyRate: room.nightlyRate, baseQuantity: room.units },
    }
    try {
      return toRoom(await http.post<ListingRoom>(endpoints.catalogue.branchRooms(room.branchId), body, { headers: { 'Idempotency-Key': createKey } }))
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

  /** The room with Booking's read-only price, units and discount (PP-ROOM-S03). */
  async getRoomDetails(roomId: string, signal?: AbortSignal): Promise<RoomDetails> {
    try {
      return toRoomDetails(await http.get<RoomDetail>(endpoints.catalogue.room(roomId), { signal }))
    } catch (error) {
      // Catalogue answers 400 to an ID in the wrong format, e.g. from a cut-off link: that room isn't there either
      if (isApiError(error) && error.status === 400) throw new ApiError({ kind: 'http', status: 404, code: ApiErrorCode.NOT_FOUND, message: 'Room not found.', cause: error })
      throw error
    }
  },

  /**
   * Saves changed details with the version last read. Rejects with RoomConflict when someone
   * saved in between, or a FormRejection for field problems.
   */
  async updateRoom(roomId: string, changes: RoomChanges, version: number): Promise<Room> {
    const body: PatchRoomRequest = { version }
    if (changes.name !== undefined) body.name = changes.name
    if (changes.type !== undefined) body.roomType = changes.type
    if (changes.capacity !== undefined) body.capacity = changes.capacity
    if (changes.amenities !== undefined) body.amenities = changes.amenities
    try {
      return toRoom(await http.patch<ListingRoom>(endpoints.catalogue.room(roomId), body))
    } catch (error) {
      throw toRoomChangeError(error, updateRejections)
    }
  },

  /**
   * One JPEG or PNG, up to 5 MB, 10 per room (PP-ROOM-S05). Only rooms on sale take photos.
   * Rejects with a PhotoRejection naming the file when the Catalogue refuses it. When the
   * connection drops it is sent once more with the same key, so the photo is never added twice.
   */
  async addPhoto(roomId: string, file: File): Promise<RoomPhotos> {
    const form = new FormData()
    form.append('file', file)
    const options = { ...requestPolicies.imageUpload, headers: { 'Idempotency-Key': makeRequestKey() }, idempotent: true, retries: 1 }
    try {
      return toRoomPhotosResult(await http.post<ListingRoomImages>(endpoints.catalogue.roomImages(roomId), form, options))
    } catch (error) {
      const reason = photoReason(error)
      throw reason ? new PhotoRejection(file.name, reason, { cause: error }) : error
    }
  },

  async removePhoto(roomId: string, photoId: string): Promise<RoomPhotos> {
    return toRoomPhotosResult(await http.delete<ListingRoomImages>(endpoints.catalogue.roomImage(roomId, photoId)))
  },

  /** Every photo once, in the new order (first is the cover), with the room's version. */
  async reorderPhotos(roomId: string, photoIds: string[], version: number): Promise<RoomPhotos> {
    const body: ReorderImagesRequest = { imageIds: photoIds, version }
    try {
      return toRoomPhotosResult(await http.put<ListingRoomImages>(endpoints.catalogue.roomImageOrder(roomId), body))
    } catch (error) {
      throw toRoomChangeError(error)
    }
  },

  /**
   * Takes the room off sale and moves it to the archive (PP-ROOM-S04). Search stops showing it at
   * once; bookings already made stay. Safe to repeat: each call answers with the current state.
   */
  async archiveRoom(roomId: string): Promise<ArchiveResult> {
    const { data, status } = await http.request<ArchivedRoomDto | ListingRoom>('POST', endpoints.catalogue.archiveRoom(roomId), { idempotent: true })
    return status === 202 ? { kind: 'pending', room: toRoom(data as ListingRoom) } : { kind: 'archived', room: toArchivedRoom(data as ArchivedRoomDto) }
  },

  /** Repeats the archive call until Booking has closed the room. Rejects when time runs out. */
  async waitUntilArchived(roomId: string, { signal, intervalMs = 1000, timeoutMs = 10_000 }: { signal?: AbortSignal; intervalMs?: number; timeoutMs?: number } = {}): Promise<ArchivedRoom> {
    const deadline = Date.now() + timeoutMs
    for (;;) {
      const result = await roomService.archiveRoom(roomId)
      if (result.kind === 'archived') return result.room
      if (Date.now() + intervalMs > deadline) throw new Error('The archive is still being finished.')
      await new Promise<void>((resolve, reject) => {
        const timer = setTimeout(resolve, intervalMs)
        signal?.addEventListener('abort', () => {
          clearTimeout(timer)
          reject(signal.reason)
        })
      })
    }
  },

  async listArchivedRooms(options: { cursor?: string; signal?: AbortSignal } = {}): Promise<ArchivedRoomPage> {
    const query: Record<string, string | number> = { limit: ROOM_PAGE_SIZE }
    if (options.cursor) query.cursor = options.cursor
    const page = await http.get<ArchivedRoomPageDto>(endpoints.catalogue.archivedRooms, { query, signal: options.signal })
    return { items: page.items.map(toArchivedRoom), nextCursor: page.nextCursor }
  },
}
