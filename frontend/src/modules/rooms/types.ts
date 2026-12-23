/** The rooms module's own model. Hooks and UI see these, never the wire DTOs. */

/** Branch countries in the squad's sub-region (PP-ROOM-S01). */
export type BranchCountry = 'AU' | 'VN'

export interface City {
  id: string
  name: string
  country: BranchCountry
  /** IANA time zone. */
  timeZone: string
}

export type RoomType = 'BUNK' | 'SINGLE_TWIN' | 'DOUBLE'
/** The fixed amenity list (PP-ROOM-S06): no free-form tags. */
export type Amenity = 'FREE_WIFI' | 'KITCHEN' | 'WASHING_MACHINE' | 'PETS_ALLOWED'

/** Fixed lists the catalogue forms choose from. */
export interface CatalogueReference {
  cities: City[]
  roomTypes: RoomType[]
  amenities: { code: Amenity; label: string }[]
}

/** One address guests travel to (PP-ROOM-S01). Country and time zone come from the city. */
export interface Branch {
  id: string
  name: string
  address: string
  cityId: string
  cityName: string
  country: BranchCountry
  timeZone: string
}

export interface NewBranch {
  name: string
  address: string
  cityId: string
}
