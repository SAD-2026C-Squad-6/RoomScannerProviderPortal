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

/**
 * Where a room is in its life (PP-ROOM-S02–S04):
 * setting-up: saved, waiting for Booking to accept its price and units;
 * on-sale: guests can find and book it;
 * refused: Booking refused the price or units (see statusReason);
 * archiving: on its way to the archive.
 */
export type RoomStatus = 'setting-up' | 'on-sale' | 'refused' | 'archiving'

export interface RoomPhoto {
  id: string
  thumbnailUrl: string
  fullUrl: string
}

export interface Room {
  id: string
  branchId: string
  name: string
  type: RoomType
  /** Guests it sleeps. */
  capacity: number
  amenities: Amenity[]
  /** In order; the first is the cover. */
  photos: RoomPhoto[]
  status: RoomStatus
  statusReason: string | null
  /** Sent back with every change (optimistic concurrency). */
  version: number
}

export interface Money {
  /** Whole minor units. */
  amount: number
  currency: string
}

/** A new room with the price and units Booking keeps (PP-ROOM-S02). */
export interface NewRoom {
  branchId: string
  name: string
  type: RoomType
  capacity: number
  amenities: Amenity[]
  nightlyRate: Money
  units: number
}

export interface RoomPage {
  items: Room[]
  nextCursor: string | null
}
