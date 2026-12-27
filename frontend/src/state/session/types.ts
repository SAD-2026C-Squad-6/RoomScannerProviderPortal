export type UserRole = 'PROVIDER' | 'RECEPTIONIST'
export type AuthMethod = 'LOCAL' | 'GOOGLE'

/**
 * The signed-in provider, as returned by the login / refresh / profile responses.
 * The access token is a JWE (encrypted), so the SPA cannot decode it: user details must come
 * from response bodies, never from the token.
 */
export interface SessionUser {
  id: string
  email: string
  companyName: string
  role: UserRole
  authMethod: AuthMethod
  countryOfResidence: string
  /** Shown in the header; the initials stand in without one. */
  logoUrl?: string | null
  /** True while the PMS subscription is active (PP-PMS-S01/S02). */
  pmsEntitled: boolean
}

/**
 * - restoring: app start, waiting for the auth module to try a silent refresh.
 * - authenticated: a user and an access token are present.
 * - anonymous: signed out, never signed in, or the session expired.
 */
export type SessionStatus = 'restoring' | 'authenticated' | 'anonymous'

export type SessionEndReason = 'logout' | 'expired'

export interface SessionState {
  status: SessionStatus
  user: SessionUser | null
  /** Why the last session ended, so the login page can say "Your session expired". */
  endReason: SessionEndReason | null
}

/** What a successful login, SSO exchange or refresh hands to the session. */
export interface SessionGrant {
  accessToken: string
  /** Access-token lifetime in seconds, from the auth response. */
  expiresIn: number
  user: SessionUser
}

export type SessionAction =
  | { type: 'session/started'; user: SessionUser }
  | { type: 'session/restoreFailed' }
  | { type: 'session/ended'; reason: SessionEndReason }
  | { type: 'session/userUpdated'; changes: Partial<Omit<SessionUser, 'id'>> }
