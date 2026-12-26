/**
 * Mock data, shaped by the contract and named after the design (Sunrise Homestay, three branches,
 * the Rooms artboard's rooms). Ids are fixed so links and tests stay stable.
 */
import type {
  AmenityCode,
  ArchivedRoom,
  ListingBranch,
  ListingReferenceData,
  ListingRoom,
  ListingRoomImage,
  ProfileDto,
  ProviderCategory,
  RatingComment,
  RatingStatistics,
  RoomType,
  SearchProvider,
  SellableSnapshot,
} from '@/shared/contract'

import { placeholderPhoto } from './images'

export const PROVIDER_ID = '7d1b4c1e-0000-4000-8000-000000000001'
const T0 = '2026-09-01T03:00:00Z'

export const referenceData: ListingReferenceData = {
  providerCategories: ['Resort', 'Hotel', 'Motel/Hostel', 'Homestay'],
  roomTypes: ['BUNK', 'SINGLE_TWIN', 'DOUBLE'],
  amenities: [
    { code: 'FREE_WIFI', label: 'Free Wi-Fi' },
    { code: 'KITCHEN', label: 'Kitchen' },
    { code: 'WASHING_MACHINE', label: 'Washing machine' },
    { code: 'PETS_ALLOWED', label: 'Pets allowed' },
  ],
  cities: [
    { cityId: 'VN-DL', name: 'Da Lat', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'VN-DN', name: 'Da Nang', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'VN-HN', name: 'Hanoi', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'VN-HCM', name: 'Ho Chi Minh City', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'VN-HA', name: 'Hoi An', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'VN-NT', name: 'Nha Trang', countryCode: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
    { cityId: 'AU-MEL', name: 'Melbourne', countryCode: 'AU', timeZone: 'Australia/Melbourne' },
    { cityId: 'AU-SYD', name: 'Sydney', countryCode: 'AU', timeZone: 'Australia/Sydney' },
  ],
}

export const profile: ProfileDto = {
  id: PROVIDER_ID,
  email: 'owner@sunrisehomestay.vn',
  companyName: 'Sunrise Homestay',
  phoneDialCode: '+84',
  phoneNumber: '912345678',
  address: '12 Tran Hung Dao, Da Lat',
  country: 'VN',
  providerType: 'HOMESTAY',
  logoUrl: null,
  authProvider: 'LOCAL',
  version: 1,
}

function branch(branchId: string, name: string, address: string, cityId: string): ListingBranch {
  const city = referenceData.cities.find((entry) => entry.cityId === cityId)!
  return {
    branchId,
    name,
    address,
    cityId,
    cityName: city.name,
    countryCode: city.countryCode,
    timeZone: city.timeZone,
    providerCategory: 'Homestay',
    version: 1,
    createdAt: T0,
    updatedAt: T0,
  }
}

export const branches: ListingBranch[] = [
  branch('b-dalat', 'Sunrise Da Lat', '12 Tran Hung Dao', 'VN-DL'),
  branch('b-nhatrang', 'Sunrise Nha Trang', '45 Tran Phu', 'VN-NT'),
  branch('b-hoian', 'Sunrise Hoi An', '8 Nguyen Duy Hieu', 'VN-HA'),
]

let imageSeed = 0
export function makeImage(label: string, position: number, id = `img-${++imageSeed}`): ListingRoomImage {
  const url = placeholderPhoto(label, position + imageSeed)
  return { imageId: id, thumbnailUrl: url, fullUrl: url, contentType: 'image/jpeg', position }
}

interface RoomSeed {
  id: string
  name: string
  branchId: string
  roomType: RoomType
  capacity: number
  amenities: AmenityCode[]
  /** USD cents. */
  price: number
  quantity: number
  photos: number
  packageId: string | null
}

const roomSeeds: RoomSeed[] = [
  { id: 'r-deluxe', name: 'Deluxe Double', branchId: 'b-dalat', roomType: 'DOUBLE', capacity: 3, amenities: ['FREE_WIFI', 'KITCHEN'], price: 15556, quantity: 6, photos: 4, packageId: 'p-winter' },
  { id: 'r-family', name: 'Family Suite', branchId: 'b-dalat', roomType: 'DOUBLE', capacity: 4, amenities: ['FREE_WIFI', 'WASHING_MACHINE'], price: 23000, quantity: 3, photos: 3, packageId: 'p-longstay' },
  { id: 'r-twin', name: 'Standard Twin', branchId: 'b-nhatrang', roomType: 'SINGLE_TWIN', capacity: 2, amenities: ['FREE_WIFI'], price: 9000, quantity: 10, photos: 2, packageId: null },
  { id: 'r-bungalow', name: 'Garden Bungalow', branchId: 'b-hoian', roomType: 'DOUBLE', capacity: 2, amenities: ['PETS_ALLOWED', 'KITCHEN'], price: 18000, quantity: 2, photos: 2, packageId: 'p-winter' },
  { id: 'r-lake', name: 'Lake View Double', branchId: 'b-dalat', roomType: 'DOUBLE', capacity: 2, amenities: ['FREE_WIFI'], price: 17000, quantity: 4, photos: 7, packageId: null },
  { id: 'r-attic', name: 'Attic Single', branchId: 'b-dalat', roomType: 'SINGLE_TWIN', capacity: 1, amenities: ['FREE_WIFI'], price: 6000, quantity: 1, photos: 0, packageId: null },
  { id: 'r-dorm', name: 'Backpacker Bunk', branchId: 'b-nhatrang', roomType: 'BUNK', capacity: 1, amenities: ['FREE_WIFI', 'WASHING_MACHINE'], price: 1800, quantity: 12, photos: 1, packageId: null },
]

export interface MockRoom extends ListingRoom {
  sellable: SellableSnapshot | null
  packageId: string | null
}

export const rooms: MockRoom[] = roomSeeds.map((seed) => ({
  roomId: seed.id,
  branchId: seed.branchId,
  name: seed.name,
  roomType: seed.roomType,
  capacity: seed.capacity,
  amenities: seed.amenities,
  images: Array.from({ length: seed.photos }, (_, index) => makeImage(`${seed.name} ${index + 1}`, index, `img-${seed.id}-${index + 1}`)),
  status: 'ACTIVE',
  statusReason: null,
  providerCategory: 'Homestay',
  version: 1,
  createdAt: T0,
  updatedAt: T0,
  packageId: seed.packageId,
  sellable: {
    pricePerNight: { amount: seed.price, currency: 'USD' },
    baseQuantity: seed.quantity,
    discount: null,
    asOf: T0,
  },
}))

export const archivedRooms: ArchivedRoom[] = [
  { roomId: 'r-old-loft', branchId: 'b-dalat', name: 'Old Loft', roomType: 'DOUBLE', capacity: 2, amenities: ['FREE_WIFI'], archivedAt: '2026-11-02T08:30:00Z' },
  { roomId: 'r-old-dorm', branchId: 'b-hoian', name: 'Courtyard Dorm', roomType: 'BUNK', capacity: 1, amenities: [], archivedAt: '2026-10-14T02:10:00Z' },
]

const commentTexts: [number, string][] = [
  [4, 'Good location, five minutes from the beach. The air conditioning was loud at night.'],
  [5, 'Helpful host and easy parking. We will come back for the flower festival.'],
  [3, 'Nice room, but check-in took forty minutes because nobody was at the desk.'],
  [5, 'The kids loved the garden. Breakfast was generous and the room was warm.'],
  [4, 'Quiet and warm. The wifi dropped a few times in the evening.'],
  [5, 'The lake at sunrise was worth the trip. Spotless room.'],
  [2, 'The room smelled of damp and the hot water ran out twice.'],
  [5, 'Lovely staff who helped us book a motorbike tour.'],
  [4, 'Comfortable beds. A bit far from the night market.'],
  [5, 'Best homestay in Da Lat. The coffee alone is worth it.'],
]

export const ratingComments: RatingComment[] = Array.from({ length: 46 }, (_, index) => {
  const [stars, comment] = commentTexts[index % commentTexts.length]!
  const day = new Date(Date.UTC(2026, 11, 18) - index * 2.5 * 86_400_000)
  return { reviewId: `rv-${index + 1}`, overallStars: stars, comment, createdAt: day.toISOString() }
})

export const ratingStatistics: Omit<RatingStatistics, 'comments' | 'commentsCursor'> = {
  providerId: PROVIDER_ID,
  overall: { average: 4.6, count: 128 },
  totalReviews: 128,
  subcategories: {
    service: {
      average: 4.5,
      count: 121,
      feedback: [
        { optionCode: 'FAST_CHECK_IN', label: 'Fast check-in', count: 64, percent: 52.9, starGroup: 'STARS_4_5' },
        { optionCode: 'HELPFUL_TIPS', label: 'Helpful local tips', count: 48, percent: 39.7, starGroup: 'STARS_4_5' },
        { optionCode: 'SLOW_REPLY', label: 'Slow to reply', count: 9, percent: 7.4, starGroup: 'STARS_1_2' },
      ],
    },
    friendliness: {
      average: 4.8,
      count: 118,
      feedback: [
        { optionCode: 'WARM_WELCOME', label: 'Warm welcome', count: 90, percent: 76.3, starGroup: 'STARS_4_5' },
        { optionCode: 'ENGLISH_SPOKEN', label: 'Staff speak English', count: 22, percent: 18.6, starGroup: 'STAR_3' },
        { optionCode: 'UNFRIENDLY', label: 'Unfriendly staff', count: 6, percent: 5.1, starGroup: 'STARS_1_2' },
      ],
    },
    room: {
      average: 4.3,
      count: 125,
      feedback: [
        { optionCode: 'CLEAN', label: 'Clean room', count: 70, percent: 56, starGroup: 'STARS_4_5' },
        { optionCode: 'NOISY', label: 'Noisy at night', count: 31, percent: 24.8, starGroup: 'STAR_3' },
        { optionCode: 'SMALL', label: 'Smaller than pictured', count: 24, percent: 19.2, starGroup: 'STARS_1_2' },
      ],
    },
  },
}

const otherProviders: [string, ProviderCategory, string, AmenityCode[], RoomType[], number | null, number][] = [
  ['Pine Hill Lodge', 'Hotel', 'VN-DL', ['FREE_WIFI', 'WASHING_MACHINE'], ['DOUBLE', 'SINGLE_TWIN'], 4.4, 212],
  ['Valley Mist Homestay', 'Homestay', 'VN-DL', ['FREE_WIFI', 'KITCHEN'], ['DOUBLE'], 4.7, 88],
  ['Đà Lạt Garden Resort', 'Resort', 'VN-DL', ['FREE_WIFI', 'PETS_ALLOWED'], ['DOUBLE'], 4.2, 340],
  ['Cloud Nine Hostel', 'Motel/Hostel', 'VN-DL', ['FREE_WIFI', 'WASHING_MACHINE', 'KITCHEN'], ['BUNK'], 4.0, 510],
  ['Seaside Pearl Hotel', 'Hotel', 'VN-NT', ['FREE_WIFI'], ['DOUBLE', 'SINGLE_TWIN'], 4.1, 640],
  ['Coral Bay Resort', 'Resort', 'VN-NT', ['FREE_WIFI', 'KITCHEN'], ['DOUBLE'], 4.6, 290],
  ['Nha Trang Backpackers', 'Motel/Hostel', 'VN-NT', ['FREE_WIFI', 'WASHING_MACHINE'], ['BUNK', 'SINGLE_TWIN'], 3.8, 950],
  ['Lantern House', 'Homestay', 'VN-HA', ['FREE_WIFI', 'KITCHEN', 'PETS_ALLOWED'], ['DOUBLE'], 4.9, 61],
  ['Riverside Old Town Hotel', 'Hotel', 'VN-HA', ['FREE_WIFI'], ['DOUBLE', 'SINGLE_TWIN'], 4.3, 402],
  ['An Bàng Beach Villas', 'Resort', 'VN-HA', ['FREE_WIFI', 'KITCHEN'], ['DOUBLE'], null, 0],
  ['Saigon Riverside Suites', 'Hotel', 'VN-HCM', ['FREE_WIFI', 'WASHING_MACHINE'], ['DOUBLE', 'SINGLE_TWIN'], 4.5, 820],
  ['District 1 Pods', 'Motel/Hostel', 'VN-HCM', ['FREE_WIFI'], ['BUNK'], 3.9, 1200],
  ['Thao Dien Homestay', 'Homestay', 'VN-HCM', ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE'], ['DOUBLE'], 4.8, 140],
  ['Old Quarter Inn', 'Hotel', 'VN-HN', ['FREE_WIFI'], ['DOUBLE', 'SINGLE_TWIN'], 4.2, 730],
  ['West Lake Homestay', 'Homestay', 'VN-HN', ['FREE_WIFI', 'KITCHEN', 'PETS_ALLOWED'], ['DOUBLE', 'SINGLE_TWIN'], 4.6, 205],
  ['Hoan Kiem Hostel', 'Motel/Hostel', 'VN-HN', ['FREE_WIFI', 'WASHING_MACHINE'], ['BUNK'], 4.1, 1600],
  ['My Khe Beach Resort', 'Resort', 'VN-DN', ['FREE_WIFI', 'KITCHEN'], ['DOUBLE'], 4.4, 560],
  ['Dragon Bridge Hotel', 'Hotel', 'VN-DN', ['FREE_WIFI'], ['DOUBLE', 'SINGLE_TWIN'], 4.0, 380],
  ['Harbour View Hotel', 'Hotel', 'AU-SYD', ['FREE_WIFI', 'WASHING_MACHINE'], ['DOUBLE'], 4.3, 900],
  ['Bondi Backpackers', 'Motel/Hostel', 'AU-SYD', ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE'], ['BUNK', 'SINGLE_TWIN'], 3.7, 1100],
  ['Laneway Homestay', 'Homestay', 'AU-MEL', ['FREE_WIFI', 'KITCHEN', 'PETS_ALLOWED'], ['DOUBLE'], 4.7, 95],
  ['Yarra Riverside Resort', 'Resort', 'AU-MEL', ['FREE_WIFI'], ['DOUBLE'], 4.5, 310],
]

export interface MockSearchProvider extends SearchProvider {
  cityId: string
  /** Words full-text search matches against (name, city, description). */
  text: string
}

const prices: Record<RoomType, number> = { BUNK: 1500, SINGLE_TWIN: 6500, DOUBLE: 12000 }

export const searchProviders: MockSearchProvider[] = [
  {
    providerId: PROVIDER_ID,
    name: 'Sunrise Homestay',
    logoUrl: null,
    type: 'Homestay',
    amenities: ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED'],
    roomTypes: ['DOUBLE', 'SINGLE_TWIN', 'BUNK'],
    roomSummaries: rooms.map((room) => ({ roomId: room.roomId, roomType: room.roomType, quantityAvailable: 2, pricePerNight: room.sellable!.pricePerNight })),
    rating: { overall: { average: 4.6, count: 128 } },
    cityId: 'VN-DL',
    text: 'Sunrise Homestay Da Lat Nha Trang Hoi An lake garden',
  },
  ...otherProviders.map(([name, type, cityId, amenities, roomTypes, average, count], index): MockSearchProvider => {
    const city = referenceData.cities.find((entry) => entry.cityId === cityId)!
    return {
      providerId: `sp-${index + 1}`,
      name,
      logoUrl: null,
      type,
      amenities,
      roomTypes,
      roomSummaries: roomTypes.map((roomType, roomIndex) =>
        index % 7 === 3 && roomIndex === 0
          ? { roomId: `sp-${index + 1}-r${roomIndex}`, roomType, quantityAvailable: null, pricePerNight: null, availabilityStatus: 'CHECK_AVAILABILITY' as const }
          : {
              roomId: `sp-${index + 1}-r${roomIndex}`,
              roomType,
              quantityAvailable: (index + roomIndex) % 5,
              pricePerNight: { amount: prices[roomType] + ((index * 700) % 4000), currency: city.countryCode === 'AU' ? 'AUD' : 'USD' },
            },
      ),
      rating: index === 9 ? { status: 'UNAVAILABLE' as const } : { overall: { average, count } },
      cityId,
      text: `${name} ${city.name} ${type}`,
    }
  }),
]
