/** The provider's account as the profile screen uses it; the service maps Account's DTOs to this. */

export type ProviderCategory = 'Resort' | 'Hotel' | 'Motel/Hostel' | 'Homestay'

export interface Profile {
  id: string
  /** The sign-in email: shown, not edited here. */
  email: string
  companyName: string
  /** +<dial code><digits>. */
  phone: string
  address: string
  /** ISO code. */
  country: string
  category: ProviderCategory | null
  logoUrl: string | null
  signInMethod: 'password' | 'google'
  version: number
}

/** What the host can change (PP-PROFILE-S01). */
export interface ProfileChanges {
  companyName: string
  phone: string
  address: string
  country: string
  category: ProviderCategory
}
