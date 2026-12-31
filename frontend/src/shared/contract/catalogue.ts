/**
 * Catalogue and Search DTOs, mirroring contract/catalogue-search.openapi.json (1.0.0-draft).
 * Services read these and map them to view models; mocks serve them. Keep names as in the schema.
 */

export type ResourceId = string
export type CityId = string
export type UtcTimestamp = string
/** YYYY-MM-DD, no time zone. */
export type IsoDate = string

export interface Money {
  /** Whole minor units (cents for USD and AUD; VND has none). */
  amount: number
  currency: string
}

export type ProviderCategory = 'Resort' | 'Hotel' | 'Motel/Hostel' | 'Homestay'
export type RoomType = 'BUNK' | 'SINGLE_TWIN' | 'DOUBLE'
export type AmenityCode = 'FREE_WIFI' | 'KITCHEN' | 'WASHING_MACHINE' | 'PETS_ALLOWED'
export type RoomStatus = 'DRAFT' | 'ACTIVE' | 'ARCHIVE_PENDING'
export type BranchCountry = 'AU' | 'VN'

export interface ReferenceCity {
  cityId: CityId
  name: string
  countryCode: BranchCountry
  /** IANA time zone. */
  timeZone: string
}

export interface ListingReferenceData {
  providerCategories: ProviderCategory[]
  roomTypes: RoomType[]
  amenities: { code: AmenityCode; label: string }[]
  cities: ReferenceCity[]
}

export interface CreateBranchRequest {
  name: string
  address: string
  cityId: CityId
}

export interface ListingBranch {
  branchId: ResourceId
  name: string
  address: string
  cityId: CityId
  cityName: string
  countryCode: BranchCountry
  timeZone: string
  /** Null until the host has chosen a business type on their profile. */
  providerCategory: ProviderCategory | null
  version: number
  createdAt: UtcTimestamp
  updatedAt: UtcTimestamp
}

export interface ListingRoomImage {
  imageId: ResourceId
  thumbnailUrl: string
  fullUrl: string
  contentType: 'image/jpeg' | 'image/png'
  /** 0 is the cover. */
  position: number
}

export interface ListingRoomImages {
  roomId: ResourceId
  images: ListingRoomImage[]
  version: number
}

export interface ListingRoom {
  roomId: ResourceId
  branchId: ResourceId
  name: string
  roomType: RoomType
  capacity: number
  amenities: AmenityCode[]
  images: ListingRoomImage[]
  status: RoomStatus
  /** Why Booking refused a DRAFT, otherwise null. */
  statusReason: string | null
  /** Null until the host has chosen a business type on their profile. */
  providerCategory: ProviderCategory | null
  version: number
  createdAt: UtcTimestamp
  updatedAt: UtcTimestamp
}

export interface ArchivedRoom {
  roomId: ResourceId
  branchId: ResourceId
  name: string
  roomType: RoomType
  capacity: number
  amenities: AmenityCode[]
  archivedAt: UtcTimestamp
}

export interface CreateSellableInput {
  nightlyRate: Money
  baseQuantity: number
  packageId?: ResourceId | null
}

export interface CreateRoomRequest {
  name: string
  roomType: RoomType
  capacity: number
  amenities: AmenityCode[]
  sellable: CreateSellableInput
}

export interface PatchRoomRequest {
  name?: string
  roomType?: RoomType
  capacity?: number
  amenities?: AmenityCode[]
  version: number
}

export interface DiscountSnapshot {
  packageId: ResourceId
  name: string
  type: 'PERCENT' | 'FIXED'
  value: number
  currency: string | null
  effectiveUntil: UtcTimestamp | null
}

export interface SellableSnapshot {
  pricePerNight: Money
  baseQuantity: number
  discount: DiscountSnapshot | null
  asOf: UtcTimestamp
}

export interface RoomDetail extends ListingRoom {
  /** Booking's read model; may lag, and null when it cannot be read. */
  sellable: SellableSnapshot | null
  sellableStatus?: 'UNAVAILABLE'
}

export interface Page<T> {
  items: T[]
  nextCursor: string | null
}

export type ListingBranchPage = Page<ListingBranch>
export type ListingRoomPage = Page<ListingRoom>
export type ArchivedRoomPage = Page<ArchivedRoom>

export interface ReorderImagesRequest {
  imageIds: ResourceId[]
  version: number
}

// ---- Ratings (live Customer Portal round trip) ----

export interface RatingAggregate {
  average: number | null
  count: number
}

export interface FeedbackStatistic {
  optionCode: string
  label: string
  count: number
  percent: number
  /** Null while Customer Portal doesn't send it; optionCode names the group too. */
  starGroup: 'STARS_1_2' | 'STAR_3' | 'STARS_4_5' | null
}

export interface RatingSubcategory {
  average: number | null
  count: number
  feedback: FeedbackStatistic[]
}

export interface RatingComment {
  reviewId: ResourceId
  overallStars: number
  comment: string
  createdAt: UtcTimestamp
}

export type RatingScope = 'OVERALL' | 'SERVICE' | 'FRIENDLINESS' | 'ROOM'

export interface RatingStatistics {
  providerId: ResourceId
  overall: RatingAggregate | null
  subcategories: { service: RatingSubcategory | null; friendliness: RatingSubcategory | null; room: RatingSubcategory | null } | null
  totalReviews: number
  comments: RatingComment[] | null
  commentsCursor: string | null
}

// ---- Search ----

export type SearchRoomSummary =
  | { roomId: ResourceId; name: string; roomType: RoomType; quantityAvailable: number; pricePerNight: Money }
  | { roomId: ResourceId; name: string; roomType: RoomType; quantityAvailable: null; pricePerNight: null; availabilityStatus: 'CHECK_AVAILABILITY' }

export interface SearchProvider {
  providerId: ResourceId
  name: string
  logoUrl: string | null
  type: ProviderCategory
  amenities: AmenityCode[]
  roomTypes: RoomType[]
  roomSummaries: SearchRoomSummary[]
  rating: { overall: RatingAggregate; comments: RatingComment[] } | { status: 'UNAVAILABLE' }
}

export interface SearchPage {
  providers: SearchProvider[]
  nextCursor: string | null
}

export interface SearchQuery {
  cityId?: CityId
  term?: string
  providerType?: ProviderCategory
  roomType?: RoomType
  amenities?: AmenityCode[]
  checkIn?: IsoDate
  checkOut?: IsoDate
  guests?: number
  cursor?: string
  limit?: number
}

// ---- Errors ----

export interface ApiErrorBody {
  code: string
  message: string
  details?: { field: string; issue: string }[]
}
