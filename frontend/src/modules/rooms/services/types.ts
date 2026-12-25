/**
 * Rooms module types. DTOs mirror the frontend REST contract (SwaggerHub
 * rmit-271/roomscanner-provider-portal-frontend-api 1.0.0-draft); view models are what hooks
 * and UI see. Only services read DTOs.
 */
import type { IsoDate } from '@/utils/dates'

// ---- DTOs (contract) -------------------------------------------------------------------

export type RoomStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVE_PENDING'

export interface MoneyDto {
  /** Whole minor units. */
  amount: number
  currency: string
}

export interface ImageSummaryDto {
  imageId: string
  thumbnailUrl: string
  fullUrl: string
  contentType?: string
  /** 0 is the cover. */
  position: number
}

export interface ListingRoomDto {
  roomId: string
  branchId: string
  name: string
  roomType: string
  capacity: number
  amenities: string[]
  images: ImageSummaryDto[]
  status: RoomStatus
  /** Why Booking refused a DRAFT, else null. */
  statusReason: string | null
  providerCategory?: string | null
  version: number
  createdAt?: string
  updatedAt?: string
}

export interface SellableSnapshotDto {
  pricePerNight?: MoneyDto | null
  baseQuantity?: number | null
  asOf?: string | null
}

export interface RoomDetailDto extends ListingRoomDto {
  /** Booking's read model; may lag, and is null when it cannot be read. */
  sellable: SellableSnapshotDto | null
  sellableStatus?: string | null
}

export interface ListingRoomImagesDto {
  roomId: string
  images: ImageSummaryDto[]
  /** The room's new version; null for an archived room. */
  version: number | null
}

export interface ListingBranchDto {
  branchId: string
  name: string
  address: string
  cityId: string
  cityName: string
  countryCode: string
  timeZone?: string
  version: number
}

/** The contract lists amenities as codes; the current Catalogue build sends { code, label }. */
export type AmenityOptionDto = string | { code: string; label?: string | null }

export interface ListingReferenceDataDto {
  providerCategories?: string[]
  roomTypes?: string[]
  amenities?: AmenityOptionDto[]
}

/** Proposed Booking response (context.md §10.2): remaining rooms per night. */
export interface RoomAvailabilityDto {
  roomId: string
  from: IsoDate
  to: IsoDate
  nights: { date: IsoDate; available: number; total: number }[]
}

// ---- View models -----------------------------------------------------------------------

export interface RoomImage {
  id: string
  thumbnailUrl: string
  fullUrl: string
  /** 0 is the cover. */
  position: number
}

export interface Money {
  amount: number
  currency: string
}

export interface RoomSellable {
  pricePerNight: Money | null
  baseQuantity: number | null
  asOf: string | null
}

export interface Room {
  id: string
  branchId: string
  name: string
  roomType: string
  capacity: number
  amenities: string[]
  /** Sorted by position; the first is the cover. */
  images: RoomImage[]
  status: RoomStatus
  statusReason: string | null
  /** Sent back with every edit (optimistic concurrency). */
  version: number
  /** Only on a room opened by ID; undefined on list items, null when Booking's data is unavailable. */
  sellable?: RoomSellable | null
}

export interface RoomImages {
  images: RoomImage[]
  version: number | null
}

export interface RoomPage {
  rooms: Room[]
  nextCursor: string | null
}

export interface Branch {
  id: string
  name: string
  cityName: string
  countryCode: string
}

export interface AmenityOption {
  code: string
  label: string
}

export interface RoomReferenceData {
  amenities: AmenityOption[]
  roomTypes: string[]
}

export interface NightAvailability {
  available: number
  total: number
}

export interface RoomAvailability {
  from: IsoDate
  to: IsoDate
  /** By ISO date. A night that is missing has no known stock. */
  nights: Record<IsoDate, NightAvailability>
}
