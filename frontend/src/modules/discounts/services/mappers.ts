/** Discount DTOs → the discounts module's models. The only code that reads their wire names. */
import type { DiscountPackageDto, RoomPolicyDto } from '@/shared/contract'

import type { DiscountPackage, RoomPolicy } from '../types'

export function toPackage(dto: DiscountPackageDto): DiscountPackage {
  return {
    id: dto.packageId,
    name: dto.name,
    kind: dto.type === 'PERCENT' ? 'percent' : 'amount',
    value: dto.value,
    currency: dto.currency,
    active: dto.status === 'ACTIVE',
    roomCount: dto.roomCount,
    version: dto.version,
    cancelledAt: dto.cancelledAt,
  }
}

export function toRoomPolicy(dto: RoomPolicyDto): RoomPolicy {
  return { roomId: dto.roomId, roomName: dto.roomName, branchName: dto.branchName, price: dto.pricePerNight, packageId: dto.packageId }
}

export const isPackageDto = (value: unknown): value is DiscountPackageDto => typeof value === 'object' && value !== null && 'packageId' in value && 'status' in value
