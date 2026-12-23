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
