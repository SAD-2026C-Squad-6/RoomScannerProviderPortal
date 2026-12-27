/**
 * Every route path in one place, so links never hard-code URLs. Path builders encode ids.
 * Pages and filters keep their state in the query string (bookmarkable, survives reloads).
 */
const id = (value: string) => encodeURIComponent(value)

export const paths = {
  today: '/',
  bookings: '/bookings',
  booking: (bookingRef: string) => `/bookings/${id(bookingRef)}`,
  rooms: '/rooms',
  archivedRooms: '/rooms/archived',
  room: (roomId: string) => `/rooms/${id(roomId)}`,
  editRoom: (roomId: string) => `/rooms/${id(roomId)}/edit`,
  discounts: '/discounts',
  search: '/search',
  ratings: '/ratings',
  profile: '/profile',
  pmsReturn: '/profile/pms/return',
  login: '/login',
  register: '/register',
  registerCheckEmail: '/register/check-email',
  activate: '/activate',
  /** Where Google comes back to. Account's GOOGLE_REDIRECT_URI and the Google Console must have the same path. */
  ssoCallback: '/auth/google/callback',
  completeProfile: '/auth/complete-profile',
} as const

/** Router patterns for pages with ids (the path builders above encode real ids). */
export const routePatterns = {
  booking: '/bookings/:bookingRef',
  room: '/rooms/:roomId',
} as const

/** Where to go after sign-in when the user didn't ask for a page. */
export const homePath = paths.today
