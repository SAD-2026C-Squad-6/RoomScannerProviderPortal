import type { ListingBranch, ListingReferenceData, ListingRoom, ListingRoomImage } from '@/shared/contract'

import type { Branch, CatalogueReference, Room, RoomPhoto, RoomStatus } from '../types'

export function toBranch(dto: ListingBranch): Branch {
  return {
    id: dto.branchId,
    name: dto.name,
    address: dto.address,
    cityId: dto.cityId,
    cityName: dto.cityName,
    country: dto.countryCode,
    timeZone: dto.timeZone,
  }
}

export function toCatalogueReference(dto: ListingReferenceData): CatalogueReference {
  return {
    cities: dto.cities.map((city) => ({ id: city.cityId, name: city.name, country: city.countryCode, timeZone: city.timeZone })),
    roomTypes: [...dto.roomTypes],
    amenities: dto.amenities.map((amenity) => ({ code: amenity.code, label: amenity.label })),
  }
}

function toRoomStatus(dto: Pick<ListingRoom, 'status' | 'statusReason'>): RoomStatus {
  switch (dto.status) {
    case 'ACTIVE':
      return 'on-sale'
    case 'ARCHIVE_PENDING':
      return 'archiving'
    default:
      return dto.statusReason ? 'refused' : 'setting-up'
  }
}

export function toRoomPhotos(images: readonly ListingRoomImage[]): RoomPhoto[] {
  return [...images].sort((a, b) => a.position - b.position).map((image) => ({ id: image.imageId, thumbnailUrl: image.thumbnailUrl, fullUrl: image.fullUrl }))
}

export function toRoom(dto: ListingRoom): Room {
  return {
    id: dto.roomId,
    branchId: dto.branchId,
    name: dto.name,
    type: dto.roomType,
    capacity: dto.capacity,
    amenities: [...dto.amenities],
    photos: toRoomPhotos(dto.images),
    status: toRoomStatus(dto),
    statusReason: dto.statusReason,
    version: dto.version,
  }
}
