/** The auth module's own model. Hooks and UI see these, never the wire DTOs. */
export interface AuthUser {
  id: string
  email: string
  companyName: string
  role: 'PROVIDER' | 'RECEPTIONIST'
  authMethod: 'LOCAL' | 'GOOGLE'
  countryOfResidence: string
  logoUrl?: string | null
  pmsEntitled: boolean
}

/** A signed-in session as the auth service hands it to hooks. */
export interface AuthSession {
  accessToken: string
  /** Seconds. */
  expiresIn: number
  user: AuthUser
}

export interface LoginCredentials {
  identifierType: 'EMAIL' | 'PHONE'
  /** Email, or the phone as +<dial code><digits> (the registered representation). */
  identifier: string
  password: string
}

/** A new host account (PP-REG-S01). */
export interface Registration extends BusinessDetails {
  email: string
  password: string
  repeatPassword: string
}

/** Business details asked at sign-up and, for Google accounts, after the first Google sign-in. */
export interface BusinessDetails {
  companyName: string
  /** ISO code (PP-REG-S04). */
  countryOfResidence: string
  /** The dial code has the plus sign, e.g. +84. */
  phone: { dialCode: string; number: string }
  address: string
}

/** A Google account with no host account yet: finish sign-up before the token runs out (PP-REG-U02). */
export interface GoogleSignup {
  registrationToken: string
  email: string
  /** Epoch milliseconds. */
  expiresAt: number
}

export type GoogleSignInResult = { kind: 'signed-in'; session: AuthSession } | { kind: 'signup-required'; signup: GoogleSignup }
