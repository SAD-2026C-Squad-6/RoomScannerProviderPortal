/**
 * Why a sign-in failed, in the module's own words. The service turns the backend's answers into
 * these, so a backend that answers differently changes only the service (PP-LOGIN-M02, U06).
 */
export type LoginFailureReason =
  | 'invalid' // wrong email/phone or password, or a Google account (never says which)
  | 'locked' // too many wrong passwords for this account; the server doesn't say how long
  | 'inactive' // email not confirmed yet
  | 'unavailable' // sign-in service down: details were not checked
  | 'rate-limited' // too many requests: wait retryAfterSeconds
  | 'offline'
  | 'other'

export class LoginFailure extends Error {
  readonly reason: LoginFailureReason
  readonly retryAfterSeconds?: number

  constructor(reason: LoginFailureReason, options: { retryAfterSeconds?: number; cause?: unknown } = {}) {
    super(`Sign-in failed: ${reason}`, { cause: options.cause })
    this.name = 'LoginFailure'
    this.reason = reason
    this.retryAfterSeconds = options.retryAfterSeconds
  }
}

/** The activation link is incomplete, unknown or expired; Account doesn't say which (PP-REG-S03). Other failures (offline, down) pass through. */
export class ActivationFailure extends Error {
  constructor(options: { cause?: unknown } = {}) {
    super('The activation link does not work.', options)
    this.name = 'ActivationFailure'
  }
}

/** Why coming back from Google didn't sign the host in (PP-REG-U01, LOGIN-U01). */
export type GoogleFailureReason =
  | 'expired' // the code ran out or was used before: start again
  | 'cancelled' // the host backed out on Google's page
  | 'invalid' // the return address is missing its code
  | 'email-taken' // an account with a password already uses this email

export class GoogleFailure extends Error {
  readonly reason: GoogleFailureReason

  constructor(reason: GoogleFailureReason, options: { cause?: unknown } = {}) {
    super(`Google sign-in failed: ${reason}`, { cause: options.cause })
    this.name = 'GoogleFailure'
    this.reason = reason
  }
}
