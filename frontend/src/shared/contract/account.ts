/**
 * Account Service DTOs: NOT in a published contract yet. These follow the proposal in
 * frontend/context.md §10.2 (and the Catalogue conventions: full /api/v1 paths, `version` in the
 * body, error envelope { code, message, details }). Reconcile when Account publishes its contract.
 */
import type { ProviderCategory, UtcTimestamp } from './catalogue'

export type AuthMethod = 'LOCAL' | 'GOOGLE'
export type AccountRole = 'PROVIDER' | 'RECEPTIONIST'

export interface SessionUserDto {
  id: string
  email: string
  companyName: string
  role: AccountRole
  authMethod: AuthMethod
  /** ISO 3166-1 alpha-2. */
  countryOfResidence: string
  pmsEntitled: boolean
}

/** Login, refresh and SSO exchange (signed in). The refresh token travels as an HttpOnly cookie. */
export interface SessionResponse {
  accessToken: string
  /** Seconds until the access token expires. */
  expiresIn: number
  user: SessionUserDto
}

export interface LoginRequest {
  identifierType: 'EMAIL' | 'PHONE'
  /** Email, or the phone as +<dial code><digits> (PP-REG-M03). */
  identifier: string
  password: string
}

export interface RegisterRequest {
  email: string
  /** +<dial code><digits>. */
  phone: string
  residenceCountry: string
  companyName: string
  address: string
  password: string
}

export interface RegisterResponse {
  email: string
}

export interface ActivateRequest {
  token: string
}

export interface ResendActivationRequest {
  email: string
}

export interface SsoExchangeRequest {
  code: string
}

export type SsoExchangeResponse =
  | ({ status: 'SIGNED_IN' } & SessionResponse)
  | { status: 'SIGNUP_REQUIRED'; ticket: string; email: string; expiresAt: UtcTimestamp }

export interface CompleteProfileRequest {
  ticket: string
  phone: string
  residenceCountry: string
  companyName: string
  address: string
}

/** Login and auth error codes the UI tells apart (PP-LOGIN-M02, U06). */
export const AuthErrorCode = {
  INVALID_CREDENTIALS: 'INVALID_CREDENTIALS',
  ACCOUNT_NOT_ACTIVATED: 'ACCOUNT_NOT_ACTIVATED',
  ACCOUNT_LOCKED: 'ACCOUNT_LOCKED',
  SSO_ACCOUNT: 'SSO_ACCOUNT',
  EMAIL_TAKEN: 'EMAIL_TAKEN',
  TOKEN_EXPIRED: 'TOKEN_EXPIRED',
  TOKEN_USED: 'TOKEN_USED',
  TICKET_EXPIRED: 'TICKET_EXPIRED',
  AUTH_UNAVAILABLE: 'AUTH_UNAVAILABLE',
} as const

export interface ProfileDto {
  id: string
  email: string
  companyName: string
  phone: string
  address: string
  countryOfResidence: string
  providerCategory: ProviderCategory | null
  logoUrl: string | null
  authMethod: AuthMethod
  version: number
}

export interface PatchProfileRequest {
  companyName?: string
  phone?: string
  address?: string
  countryOfResidence?: string
  providerCategory?: ProviderCategory
  version: number
}

export type PmsStatus = 'NONE' | 'ACTIVE' | 'EXPIRED'

export interface PmsSubscriptionDto {
  status: PmsStatus
  periodStart: UtcTimestamp | null
  periodEnd: UtcTimestamp | null
  price: { amount: number; currency: string }
}

/**
 * Where Stripe sends the host back. Account appends `status=success` or `status=cancelled`
 * (proposal: the backend can't know the portal's origin in every environment).
 */
export interface PmsCheckoutRequest {
  returnUrl: string
}

export interface PmsCheckoutResponse {
  checkoutUrl: string
}
