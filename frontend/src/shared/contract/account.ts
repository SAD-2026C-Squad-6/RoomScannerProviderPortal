/**
 * Account Service DTOs: NOT in a published contract yet. These follow the proposal in
 * frontend/context.md §10.2 (and the Catalogue conventions: full /api/v1 paths, `version` in the
 * body, error envelope { code, message, details }). Reconcile when Account publishes its contract.
 */
import type { UtcTimestamp } from './catalogue'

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

/** Sign-in and refresh. The refresh token travels as an HttpOnly cookie; the user is read from the profile. */
export interface AccessTokenResponse {
  accessToken: string
}

/** SSO exchange (older proposal). */
export interface SessionResponse {
  accessToken: string
  /** Seconds until the access token expires. */
  expiresIn: number
  user: SessionUserDto
}

/** An email, or a phone number with its dial code (PP-LOGIN-S01). */
export interface SignInRequest {
  email?: string
  /** With the plus sign, e.g. +84. */
  phoneDialCode?: string
  phoneNumber?: string
  password: string
}

/** Answered with an empty 201. A 409 has an error on each of `email` and `phoneNumber` that is taken. */
export interface RegisterRequest {
  email: string
  /** With the plus sign, e.g. +84. */
  phoneDialCode: string
  phoneNumber: string
  /** Country of residence, ISO 3166-1 alpha-2. */
  country: string
  companyName: string
  address: string
  password: string
  repeatPassword: string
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
  TICKET_EXPIRED: 'TICKET_EXPIRED',
} as const

/** The accommodation categories in Account's names; the Catalogue spells them as ProviderCategory. */
export type ProviderType = 'RESORT' | 'HOTEL' | 'MOTEL_HOSTEL' | 'HOMESTAY'

/** GET /account/me, and what Account answers after a save or a new logo. */
export interface ProfileDto {
  id: string
  email: string
  /** With the plus sign, e.g. +84. */
  phoneDialCode: string
  phoneNumber: string
  /** ISO 3166-1 alpha-2. */
  country: string
  companyName: string
  address: string
  /** Null until the provider sets it. */
  providerType: ProviderType | null
  /** Null until a logo is uploaded. */
  logoUrl: string | null
  authProvider: AuthMethod
  /** Sent back with a save, to notice a change made in between. */
  version: number
}

/** PATCH /account/me. A field left out keeps its stored value. */
export interface PatchProfileRequest {
  phoneDialCode?: string
  phoneNumber?: string
  country?: string
  companyName?: string
  address?: string
  providerType?: ProviderType
  /** The version the host was looking at. */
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
