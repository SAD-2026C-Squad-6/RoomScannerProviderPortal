/** The provider's account as the profile screen uses it; the service maps Account's DTOs to this. */

export type ProviderCategory = 'Resort' | 'Hotel' | 'Motel/Hostel' | 'Homestay'

export interface Profile {
  id: string
  /** The sign-in email: shown, not edited here. */
  email: string
  companyName: string
  /** The dial code with its plus sign, and the number after it. */
  phone: { dialCode: string; number: string }
  address: string
  /** ISO code. */
  country: string
  category: ProviderCategory | null
  logoUrl: string | null
  signInMethod: 'password' | 'google'
  version: number
}

/** The PMS plan (PP-PMS-S01): USD 200 a year through the payment sandbox. */
export type PmsPlanStatus = 'none' | 'active' | 'expired'

export interface PmsPlan {
  status: PmsPlanStatus
  /** The paid year; null before the first payment. ISO timestamps. */
  period: { start: string; end: string } | null
  /** In minor units, as Account sends it. */
  price: { amount: number; currency: string }
}

/** What the host can change (PP-PROFILE-S01). */
export interface ProfileChanges {
  companyName: string
  phone: Profile['phone']
  address: string
  country: string
  category: ProviderCategory
}
