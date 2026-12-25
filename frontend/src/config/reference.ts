/**
 * Labels and badge tones for fixed lists. Components read these instead of spelling out
 * statuses, so a renamed status changes one place.
 */

export const roomTypeLabels = {
  BUNK: 'Bunk bed',
  SINGLE_TWIN: 'Single/twin bed',
  DOUBLE: 'Double bed',
} as const

/** Fallback when reference data has no label (PP-ROOM-S06). */
export const amenityLabels = {
  FREE_WIFI: 'Free Wi-Fi',
  KITCHEN: 'Kitchen',
  WASHING_MACHINE: 'Washing machine',
  PETS_ALLOWED: 'Pets allowed',
} as const

export const branchCountryNames = { VN: 'Vietnam', AU: 'Australia' } as const

/** Room lifecycle as hosts see it. */
export const roomStatusDisplay = {
  'setting-up': { label: 'Setting up', tone: 'warning' },
  'on-sale': { label: 'On sale', tone: 'success' },
  refused: { label: 'Not on sale', tone: 'danger' },
  archiving: { label: 'Being archived', tone: 'neutral' },
} as const

/** PMS plan badge on Your business (PP-PMS-S01). */
export const pmsPlanStatusDisplay = {
  none: { label: 'Not subscribed', tone: 'outline' },
  active: { label: 'Active', tone: 'success' },
  expired: { label: 'Expired', tone: 'warning' },
} as const

/** Booking badges (design "Bookings"). Cancelled ones say who cancelled. */
export const bookingStatusDisplay = {
  waiting: { label: 'Waiting', tone: 'warning' },
  confirmed: { label: 'Confirmed', tone: 'ink' },
  completed: { label: 'Completed', tone: 'neutral' },
  'cancelled-by-guest': { label: 'Cancelled by guest', tone: 'danger' },
  'cancelled-by-host': { label: 'Cancelled by you', tone: 'danger' },
} as const

/** Workflow list names (PP-ROOM-M02), in tab order. */
export const bookingViewLabels = {
  waiting: 'Waiting',
  upcoming: 'Upcoming',
  past: 'Past',
  cancelled: 'Cancelled',
  archived: 'Archived',
} as const
