import type { ListingBranch, ListingReferenceData } from '@/shared/contract'

import type { Branch, CatalogueReference } from '../types'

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
