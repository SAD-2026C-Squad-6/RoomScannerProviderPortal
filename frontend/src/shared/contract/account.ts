/**
 * Account Service DTOs, as in Backend/docs/InternalAPIListings.md (the PMS subscription isn't listed
 * there; it follows Account's code). Errors are Problem Details with `errors` by field.
 */
import type { UtcTimestamp } from './catalogue'

export type AuthMethod = 'LOCAL' | 'GOOGLE'

/** Sign-in and refresh. The refresh token travels as an HttpOnly cookie; the user is read from the profile. */
export interface AccessTokenResponse {
  accessToken: string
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

/** The email, or the phone number with its dial code, as at sign-in. The answer is the same whether or not an email goes out. */
export interface ResendActivationRequest {
  email?: string
  phoneDialCode?: string
  phoneNumber?: string
}

export interface SsoSignInRequest {
  /** The one-time code Google added to the return address. */
  token: string
}

/** A known Google account is signed in; a new one gets a registration token, good for 10 minutes. */
export type SsoSignInResponse =
  | { status: 'LOGGED_IN'; accessToken: string }
  | { status: 'REGISTRATION_REQUIRED'; registrationToken: string; email: string }

/** The details Google doesn't give. Answered with an empty 201; the host then signs in with Google. */
export interface SsoRegisterRequest {
  registrationToken: string
  /** With the plus sign, e.g. +84. */
  phoneDialCode: string
  phoneNumber: string
  /** Country of residence, ISO 3166-1 alpha-2. */
  country: string
  companyName: string
  address: string
}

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

/** The dates are null until the first payment. The price is in cents. */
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
