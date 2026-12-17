/**
 * Display labels and tones for the contract's fixed codes. The codes themselves come from the
 * contract (and GET /catalogue/reference-data); this file only says how to show them.
 */

/** Colour family for a status badge. Each UI package maps a tone to its own classes. */
export type StatusTone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'

export const roomStatusDisplay: Record<string, { label: string; tone: StatusTone; hint: string }> = {
  DRAFT: { label: 'Publishing…', tone: 'info', hint: 'Waiting for price and quantity to be accepted.' },
  ACTIVE: { label: 'Active', tone: 'success', hint: 'Listed and bookable.' },
  ARCHIVE_PENDING: { label: 'Archiving…', tone: 'warning', hint: 'Being removed from sale. It can no longer be edited.' },
}

export const roomTypeLabels: Record<string, string> = {
  BUNK: 'Bunk',
  SINGLE_TWIN: 'Single / twin',
  DOUBLE: 'Double',
}

/** Fallback labels; reference data from the server takes precedence when it has one. */
export const amenityLabels: Record<string, string> = {
  FREE_WIFI: 'Free Wi-Fi',
  KITCHEN: 'Kitchen',
  WASHING_MACHINE: 'Washing machine',
  PETS_ALLOWED: 'Pets allowed',
  PRIVATE_BATHROOM: 'Private bathroom',
  AIR_CONDITIONING: 'Air conditioning',
  DISABLED_FACILITIES: 'Facilities for disabled guests',
}

/** "SOME_CODE" → "Some code", for a code this file doesn't know yet. */
export function humanizeCode(code: string): string {
  const words = code.toLowerCase().replace(/_/g, ' ').trim()
  return words.charAt(0).toUpperCase() + words.slice(1)
}
