/** Seed discount packages (design "Discounts"). Rooms point at them through MockRoom.packageId. */
import type { DiscountPackageDto } from '@/shared/contract'

const pkg = (packageId: string, name: string, value: number, status: DiscountPackageDto['status'] = 'ACTIVE'): DiscountPackageDto => ({
  packageId,
  name,
  type: 'PERCENT',
  value,
  currency: null,
  status,
  eligibility: 'PREMIUM',
  roomCount: 0,
  version: 1,
  createdAt: '2026-10-01T02:00:00Z',
  cancelledAt: status === 'CANCELLED' ? '2026-10-01T02:00:00Z' : null,
})

export const discountPackages: DiscountPackageDto[] = [
  pkg('p-winter', 'Winter Saver', 10),
  pkg('p-longstay', 'Long Stay', 15),
  pkg('p-weekend', 'Weekend Escape', 7),
  pkg('p-early', 'Early Bird', 8, 'CANCELLED'),
]
