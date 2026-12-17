import { env } from '@/config/env'

import type { ImageSummaryDto, ListingRoomDto, RoomDetailDto, RoomImage, Room, SellableSnapshotDto, RoomSellable } from './types'

/**
 * Image URLs are absolute CDN URLs in the contract. A path (the Catalogue service serves its own
 * images today) is joined to the gateway origin so <img> loads it from the right host.
 */
export function absoluteImageUrl(url: string): string {
  return url.startsWith('/') ? `${env.gatewayUrl}${url}` : url
}

export function toRoomImages(images: readonly ImageSummaryDto[] | null | undefined): RoomImage[] {
  return [...(images ?? [])]
    .sort((a, b) => a.position - b.position)
    .map((image) => ({
      id: image.imageId,
      thumbnailUrl: absoluteImageUrl(image.thumbnailUrl),
      fullUrl: absoluteImageUrl(image.fullUrl),
      position: image.position,
    }))
}

function toSellable(dto: SellableSnapshotDto | null): RoomSellable | null {
  if (!dto) return null
  return {
    pricePerNight: dto.pricePerNight ? { amount: dto.pricePerNight.amount, currency: dto.pricePerNight.currency } : null,
    baseQuantity: dto.baseQuantity ?? null,
    asOf: dto.asOf ?? null,
  }
}

export function toRoom(dto: ListingRoomDto | RoomDetailDto): Room {
  const room: Room = {
    id: dto.roomId,
    branchId: dto.branchId,
    name: dto.name,
    roomType: dto.roomType,
    capacity: dto.capacity,
    amenities: [...(dto.amenities ?? [])],
    images: toRoomImages(dto.images),
    status: dto.status,
    statusReason: dto.statusReason ?? null,
    version: dto.version,
  }
  if ('sellable' in dto) room.sellable = toSellable(dto.sellable)
  return room
}
