import type { ListingRoomDto, Room, RoomDetailDto } from '@/modules/rooms/services/types'
import { ApiError, ApiErrorCode } from '@/shared/http'

export const ROOM_ID = '12dc8fa4-319a-45a5-a25b-cf561cb19970'
export const BRANCH_ID = '0696006e-3634-44ab-ba0a-8ba8cbde4cd0'

export function roomDto(overrides: Partial<ListingRoomDto> = {}): ListingRoomDto {
  return {
    roomId: ROOM_ID,
    branchId: BRANCH_ID,
    name: 'Deluxe Sea View',
    roomType: 'DOUBLE',
    capacity: 2,
    amenities: ['FREE_WIFI'],
    images: [
      { imageId: 'img-2', thumbnailUrl: 'https://cdn.test/t2.jpg', fullUrl: 'https://cdn.test/f2.jpg', position: 1 },
      { imageId: 'img-1', thumbnailUrl: 'https://cdn.test/t1.jpg', fullUrl: 'https://cdn.test/f1.jpg', position: 0 },
    ],
    status: 'ACTIVE',
    statusReason: null,
    providerCategory: 'Hotel',
    version: 3,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-02T00:00:00Z',
    ...overrides,
  }
}

export function roomDetailDto(overrides: Partial<RoomDetailDto> = {}): RoomDetailDto {
  return {
    ...roomDto(),
    sellable: { pricePerNight: { amount: 5000, currency: 'USD' }, baseQuantity: 4, asOf: '2026-12-16T00:00:00Z' },
    sellableStatus: 'AVAILABLE',
    ...overrides,
  }
}

export function makeRoom(overrides: Partial<Room> = {}): Room {
  return {
    id: ROOM_ID,
    branchId: BRANCH_ID,
    name: 'Deluxe Sea View',
    roomType: 'DOUBLE',
    capacity: 2,
    amenities: ['FREE_WIFI'],
    images: [
      { id: 'img-1', thumbnailUrl: 'https://cdn.test/t1.jpg', fullUrl: 'https://cdn.test/f1.jpg', position: 0 },
      { id: 'img-2', thumbnailUrl: 'https://cdn.test/t2.jpg', fullUrl: 'https://cdn.test/f2.jpg', position: 1 },
    ],
    status: 'ACTIVE',
    statusReason: null,
    version: 3,
    ...overrides,
  }
}

export function apiError(code: string, status: number, message = 'Server message.', issues: { field: string; issue: string }[] = []) {
  const kind = code === ApiErrorCode.NETWORK_ERROR ? 'network' : code === ApiErrorCode.TIMEOUT ? 'timeout' : 'http'
  return new ApiError({ kind, status, code, message, issues })
}

/** A File of a given type and size (content is zero bytes repeated). */
export function makeFile(name: string, type = 'image/jpeg', size = 1024): File {
  const file = new File(['x'], name, { type })
  Object.defineProperty(file, 'size', { value: size })
  return file
}

/** A promise you resolve or reject from the test. */
export function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}
