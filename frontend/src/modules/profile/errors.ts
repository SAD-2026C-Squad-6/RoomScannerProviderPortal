/** Someone saved the profile elsewhere since it was read: reload before saving again. */
export class ProfileConflict extends Error {
  constructor(options: { cause?: unknown } = {}) {
    super('The profile changed since it was read.', options)
    this.name = 'ProfileConflict'
  }
}

export type LogoRejectionReason = 'type' | 'size' | 'damaged'

/** Account refused the logo file. */
export class LogoRejection extends Error {
  readonly reason: LogoRejectionReason

  constructor(reason: LogoRejectionReason, options: { cause?: unknown } = {}) {
    super(`The logo was refused: ${reason}`, options)
    this.name = 'LogoRejection'
    this.reason = reason
  }
}

/** The PMS plan is already active, so there is nothing to pay for. */
export class PmsAlreadyActive extends Error {
  constructor(options: { cause?: unknown } = {}) {
    super('The PMS plan is already active.', options)
    this.name = 'PmsAlreadyActive'
  }
}
