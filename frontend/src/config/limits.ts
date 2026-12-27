/** Room images (PP-ROOM-S05; Catalogue: JPEG or PNG, 5 MB each, 10 per room). */
export const imageLimits = {
  accept: ['image/jpeg', 'image/png'] as readonly string[],
  maxBytes: 5 * 1024 * 1024,
  maxCount: 10,
} as const

/** Room form bounds (design "Add room"; Catalogue accepts 1–20 guests, Booking at least 1 unit). */
export const roomLimits = {
  nameMaxLength: 80,
  minGuests: 1,
  maxGuests: 20,
  minUnits: 1,
  maxUnits: 50,
  /** Major units of listingCurrency. */
  minPrice: 1,
  maxPrice: 10_000,
} as const

/** New rooms are priced in USD, as the design's "Price a night (USD)". */
export const listingCurrency = 'USD'

/** Discount packages (design "Discounts": a whole percent from 1 to 50). */
export const discountLimits = {
  nameMaxLength: 60,
  minPercent: 1,
  maxPercent: 50,
} as const

/** Account Service settings that its replies leave out (application.properties, app.auth.*). */
export const accountSettings = {
  accessTokenSeconds: 15 * 60,
  /** How long a new Google host has to finish signing up. */
  googleSignupSeconds: 10 * 60,
  /** This many wrong passwords in a row lock the account; a pause this long forgets them. */
  signInTries: 5,
  signInTryWindowSeconds: 60,
} as const
