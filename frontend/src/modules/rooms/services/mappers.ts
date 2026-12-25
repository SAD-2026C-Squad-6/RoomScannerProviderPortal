import type { ArchivedRoom as ArchivedRoomDto, DiscountSnapshot, ListingBranch, ListingReferenceData, ListingRoom, ListingRoomImage, RoomDetail, SellableSnapshot } from '@/shared/contract'

import type { ArchivedRoom, Branch, CatalogueReference, Room, RoomDetails, RoomDiscount, RoomPhoto, RoomStatus, Sellable } from '../types'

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
    providerCategories: [...dto.providerCategories],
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

function toDiscount(dto: DiscountSnapshot): RoomDiscount {
  return {
    packageId: dto.packageId,
    name: dto.name,
    type: dto.type === 'PERCENT' ? 'percent' : 'fixed',
    value: dto.value,
    currency: dto.currency,
    effectiveUntil: dto.effectiveUntil,
  }
}

function toSellable(dto: SellableSnapshot): Sellable {
  return { pricePerNight: { ...dto.pricePerNight }, units: dto.baseQuantity, discount: dto.discount ? toDiscount(dto.discount) : null, asOf: dto.asOf }
}

export function toRoomDetails(dto: RoomDetail): RoomDetails {
  return { ...toRoom(dto), sellable: dto.sellable ? toSellable(dto.sellable) : null, sellableUnavailable: dto.sellableStatus === 'UNAVAILABLE' }
}

export function toArchivedRoom(dto: ArchivedRoomDto): ArchivedRoom {
  return {
    id: dto.roomId,
    branchId: dto.branchId,
    name: dto.name,
    type: dto.roomType,
    capacity: dto.capacity,
    amenities: [...dto.amenities],
    archivedAt: dto.archivedAt,
  }
}
