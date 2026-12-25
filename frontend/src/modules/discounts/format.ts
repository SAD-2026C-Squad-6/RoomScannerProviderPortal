import { formatMoney } from '@/utils/money'

import type { DiscountPackage, Money } from './types'

/** "−10%" or "−$5" (a night). */
export function offText(pkg: Pick<DiscountPackage, 'kind' | 'value' | 'currency'>): string {
  return pkg.kind === 'percent' ? `−${pkg.value}%` : `−${formatMoney({ amount: pkg.value, currency: pkg.currency ?? 'USD' })}`
}

/** "Winter Saver −10%". */
export const packageLabel = (pkg: Pick<DiscountPackage, 'name' | 'kind' | 'value' | 'currency'>) => `${pkg.name} ${offText(pkg)}`

/** What a Premium guest pays a night with the package on. */
export function discountedPrice(price: Money, pkg: Pick<DiscountPackage, 'kind' | 'value' | 'currency'> | null | undefined): Money {
  if (!pkg) return price
  if (pkg.kind === 'percent') return { ...price, amount: Math.round((price.amount * (100 - pkg.value)) / 100) }
  if (pkg.currency && pkg.currency !== price.currency) return price
  return { ...price, amount: Math.max(0, price.amount - pkg.value) }
}

export const roomsText = (count: number) => (count === 1 ? '1 room' : `${count} rooms`)
