/** The auth module's own model. Hooks and UI see these, never the wire DTOs. */
export interface AuthUser {
  id: string
  email: string
  companyName: string
  role: 'PROVIDER' | 'RECEPTIONIST'
  authMethod: 'LOCAL' | 'GOOGLE'
  countryOfResidence: string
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

/** A new host account (PP-REG-S01). Phone as +<dial code><digits>; country as an ISO code. */
export interface Registration {
  email: string
  phone: string
  countryOfResidence: string
  companyName: string
  address: string
  password: string
}
