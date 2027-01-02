/**
 * API paths and per-endpoint request policies, mirroring the frontend REST contract
 * contract/provider-portal-frontend.openapi.yaml (1.1.0-draft; Catalogue part = SwaggerHub 1.0.0-draft).
 * Only services and the HTTP library use these. UI and hooks never build URLs.
 *
 * Paths are full gateway paths (they include /api/v1) and are joined to env.gatewayUrl.
 * Path parameters are URL-encoded here, so services pass raw IDs.
 */

const id = (value: string) => encodeURIComponent(value)

const CATALOGUE = '/api/v1/catalogue'

export const endpoints = {
  /** Catalogue and Search Service — contract 1.0.0-draft. */
  catalogue: {
    /** GET → ListingReferenceData (cities, categories, room types, amenities). */
    referenceData: `${CATALOGUE}/reference-data`,
    /** GET ?cursor&limit → ListingBranchPage · POST CreateBranchRequest → 201 ListingBranch. */
    branches: `${CATALOGUE}/branches`,
    /** GET → ListingBranch. */
    branch: (branchId: string) => `${CATALOGUE}/branches/${id(branchId)}`,
    /** POST CreateRoomRequest → 201 ListingRoom (DRAFT; re-fetch until ACTIVE or statusReason). */
    branchRooms: (branchId: string) => `${CATALOGUE}/branches/${id(branchId)}/rooms`,
    /** GET ?branchId&status&cursor&limit → ListingRoomPage. */
    rooms: `${CATALOGUE}/rooms`,
    /** GET → RoomDetail · PATCH PatchRoomRequest (with version) → ListingRoom. */
    room: (roomId: string) => `${CATALOGUE}/rooms/${id(roomId)}`,
    /** POST → 200 ArchivedRoom or 202 ListingRoom (ARCHIVE_PENDING). Safe to repeat. */
    archiveRoom: (roomId: string) => `${CATALOGUE}/rooms/${id(roomId)}/archive`,
    /** GET ?cursor&limit → ArchivedRoomPage. */
    archivedRooms: `${CATALOGUE}/archived-rooms`,
    /** GET → ArchivedRoom. */
    archivedRoom: (roomId: string) => `${CATALOGUE}/archived-rooms/${id(roomId)}`,
    /** POST multipart `file` (JPEG/PNG ≤ 5 MB, ≤ 10 per room) → 201 ListingRoomImages. */
    roomImages: (roomId: string) => `${CATALOGUE}/rooms/${id(roomId)}/images`,
    /** DELETE → ListingRoomImages. */
    roomImage: (roomId: string, imageId: string) => `${CATALOGUE}/rooms/${id(roomId)}/images/${id(imageId)}`,
    /** PUT ReorderImagesRequest (every imageId once, with version) → ListingRoomImages. */
    roomImageOrder: (roomId: string) => `${CATALOGUE}/rooms/${id(roomId)}/images/order`,
  },

  /**
   * GET ?cityId&term&providerType&roomType&amenities&checkIn&checkOut&guests&cursor&limit
   * → SearchPage. `amenities` repeats (amenities=A&amenities=B): pass an array.
   */
  search: '/api/v1/search',

  /**
   * GET ?scope&commentsCursor → RatingStatistics (fresh CP round trip every call, never cached).
   * `scope` is comma-separated (scope=OVERALL,SERVICE): pass scopes.join(','). Use requestPolicies.ratings.
   */
  ratings: '/api/v1/ratings',

  /**
   * Account Service auth. The HTTP library uses `refresh` for the 401 → refresh cycle.
   */
  auth: {
    register: '/api/v1/auth/form/register',
    activate: '/api/v1/auth/activate',
    resendActivation: '/api/v1/auth/activate/resend',
    login: '/api/v1/auth/form/signin',
    /** Rotates the refresh token (HttpOnly cookie) and returns a new access JWE. */
    refresh: '/api/v1/auth/refresh',
    /** Ends the session: the access token stops working and the refresh cookie is deleted. Repeatable. */
    logout: '/api/v1/auth/signout',
    /** Google's one-time code → access token, or REGISTRATION_REQUIRED + registration token for a new host. */
    googleSignIn: '/api/v1/auth/sso/google/signin',
    /** Finishes a Google sign-up with the details Google doesn't give. Doesn't sign the host in. */
    googleRegister: '/api/v1/auth/sso/google/register',
  },

  /**
   * Booking and Payment Service. NOT in a contract yet: these are the portal's
   * proposal, using the Catalogue conventions (cursor pages, error envelope).
   * When Booking publishes its contract, change these paths, shared/contract/booking.ts, the
   * bookings service mappers and the mock handlers; hooks and screens stay as they are.
   */
  booking: {
    /** GET ?status&archived&branchId&q&from&to&cursor&limit → BookingPage (API sorts: newest waiting first). */
    bookings: '/api/v1/bookings',
    /** GET ?branchId → BookingCounts (tab counts and the nav badge). */
    counts: '/api/v1/bookings/counts',
    /** GET → BookingDetail. */
    booking: (bookingRef: string) => `/api/v1/bookings/${id(bookingRef)}`,
    /** POST → 200 BookingDetail (CONFIRMED) or 202 while the held payment is released. */
    approve: (bookingRef: string) => `/api/v1/bookings/${id(bookingRef)}/approve`,
    /** POST { reason? } → BookingDetail (CANCELLED); declines a waiting request too. */
    cancel: (bookingRef: string) => `/api/v1/bookings/${id(bookingRef)}/cancel`,
    /** POST → BookingDetail with archivedAt. Changes neither status nor nights. Repeatable. */
    archive: (bookingRef: string) => `/api/v1/bookings/${id(bookingRef)}/archive`,
    /** POST → BookingDetail without archivedAt. Repeatable. */
    unarchive: (bookingRef: string) => `/api/v1/bookings/${id(bookingRef)}/unarchive`,
    /** GET ?cursor&limit → BookingPage: one room's bookings, latest stay first. */
    roomBookings: (roomId: string) => `/api/v1/rooms/${id(roomId)}/bookings`,
  },

  /**
   * Discount packages and room policies, owned by Booking and Payment. NOT in a contract yet:
   * these are the portal's proposal. Same seams as `booking` above.
   */
  discounts: {
    /** GET ?status&cursor&limit → DiscountPackagePage · POST CreateDiscountPackageRequest → 201 DiscountPackage. */
    packages: '/api/v1/discounts',
    /** PATCH PatchDiscountPackageRequest (with version) → DiscountPackage. Applies to new quotes only. */
    package: (packageId: string) => `/api/v1/discounts/${id(packageId)}`,
    /** POST → DiscountPackage (CANCELLED); its rooms go back to full price. Repeatable. */
    cancel: (packageId: string) => `/api/v1/discounts/${id(packageId)}/cancel`,
    /** GET ?cursor&limit → RoomPolicyPage: every room with its price and package. */
    roomPolicies: '/api/v1/discounts/rooms',
    /** PUT { packageId | null } → RoomPolicy. One package per room; replaces the current one. */
    roomPolicy: (roomId: string) => `/api/v1/rooms/${id(roomId)}/discount`,
  },

  /** Account Service profile and PMS subscription. */
  account: {
    /** GET → ProfileDto · PATCH PatchProfileRequest (with version) → ProfileDto. */
    me: '/api/v1/account/me',
    /** PUT multipart `file` → ProfileDto (server resizes and compresses). */
    logo: '/api/v1/account/me/logo',
    /** GET → PmsSubscriptionDto. */
    pmsSubscription: '/api/v1/account/me/subscription',
    /** POST PmsCheckoutRequest → { checkoutUrl } (Stripe Checkout). 409 when already active. */
    pmsCheckout: '/api/v1/account/me/subscription/checkout',
  },
} as const

/** Paths whose 401 means "wrong credentials", not "token expired": never refresh for them. */
export const authPathsWithoutRefresh: readonly string[] = [
  endpoints.auth.login,
  endpoints.auth.register,
  endpoints.auth.refresh,
  endpoints.auth.logout,
  endpoints.auth.googleSignIn,
  endpoints.auth.googleRegister,
]

/** Paths that need the refresh cookie sent cross-origin (prefix match). */
export const credentialedPathPrefix = '/api/v1/auth/'

/** Contract limits shared by every cursor-paged list. */
export const paging = { defaultLimit: 20, maxLimit: 50 } as const

/** Request options the contract prescribes for specific endpoints. Spread into the http call. */
export const requestPolicies = {
  /**
   * The backend resends to CP after 1 s, 3 s and 9 s inside ONE call ("configure the gateway
   * timeout above 15 seconds"), so the browser waits up to 20 s and does not resend itself.
   * On RATINGS_UNAVAILABLE show "Ratings are unavailable right now." with a manual retry.
   */
  ratings: { timeoutMs: 20_000, retries: 0 },
  /** Search asks CP for the rating inside the same call, so it can take just as long. */
  search: { timeoutMs: 20_000, retries: 0 },
  /** Archive is documented as repeatable ("returns the current state"), so it may be resent. */
  archiveRoom: { idempotent: true },
  /** Archive and unarchive only set a flag, so resending them is safe. Approve and cancel are not resent. */
  bookingFlag: { idempotent: true },
  /** Uploads up to 5 MB need longer than the default 15 s on slow links. */
  imageUpload: { timeoutMs: 60_000 },
} as const

/** Google's own sign-in page. The website opens it directly; Account only redeems the code it gives back. */
export const googleSignInPage = 'https://accounts.google.com/o/oauth2/v2/auth'
