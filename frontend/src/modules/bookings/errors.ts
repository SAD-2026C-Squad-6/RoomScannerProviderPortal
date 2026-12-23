import type { BookingDetails } from './types'

/**
 * The booking moved on before the host's answer arrived: the guest cancelled, or another
 * receptionist answered first. Carries the latest booking when the server sent it.
 */
export class BookingConflict extends Error {
  readonly current: BookingDetails | null

  constructor(current: BookingDetails | null, options: { cause?: unknown } = {}) {
    super('The booking changed before this request.', options)
    this.name = 'BookingConflict'
    this.current = current
  }
}
