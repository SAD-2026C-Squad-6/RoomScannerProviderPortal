/**
 * Why a sign-in failed, in the module's own words. The service turns backend codes into these, so a
 * backend that names its codes differently changes only the service (PP-LOGIN-M02, U06).
 */
export type LoginFailureReason =
  | 'invalid' // wrong email/phone or password (never says which)
  | 'locked' // too many failures: wait retryAfterSeconds
  | 'inactive' // email not confirmed yet
  | 'sso' // account signs in with Google
  | 'unavailable' // sign-in service down: details were not checked
  | 'rate-limited'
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

/** Why an activation link didn't work (PP-REG-S03). Other failures (offline, down) pass through. */
export type ActivationFailureReason =
  | 'expired' // send a new link
  | 'used' // most likely already confirmed: sign in
  | 'invalid' // incomplete or unknown link

export class ActivationFailure extends Error {
  readonly reason: ActivationFailureReason

  constructor(reason: ActivationFailureReason, options: { cause?: unknown } = {}) {
    super(`Activation failed: ${reason}`, { cause: options.cause })
    this.name = 'ActivationFailure'
    this.reason = reason
  }
}
