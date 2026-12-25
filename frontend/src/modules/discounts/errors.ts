import type { DiscountPackage } from './types'

/** Someone changed the package since it was read: reload before saving again. */
export class PackageConflict extends Error {
  readonly current: DiscountPackage | null

  constructor(current: DiscountPackage | null, options: { cause?: unknown } = {}) {
    super('The package changed since it was read.', options)
    this.name = 'PackageConflict'
    this.current = current
  }
}
