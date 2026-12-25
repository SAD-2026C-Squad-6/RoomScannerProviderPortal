/**
 * Discount DTOs (Booking and Payment). PROPOSED (frontend/context.md §10.2), not a published
 * contract: the discounts service maps these, so a different shape later changes this file, the
 * mappers and the mocks only.
 */
import type { Money, ResourceId, UtcTimestamp } from './catalogue'

export type DiscountTypeDto = 'PERCENT' | 'FIXED'
export type DiscountStatusDto = 'ACTIVE' | 'CANCELLED'

export interface DiscountPackageDto {
  packageId: ResourceId
  name: string
  type: DiscountTypeDto
  /** Whole percent for PERCENT; minor units a night for FIXED. */
  value: number
  /** Set for FIXED. */
  currency: string | null
  status: DiscountStatusDto
  /** Only Premium members get package discounts (PP-DISCOUNT-S01). */
  eligibility: 'PREMIUM'
  /** Rooms using it now. */
  roomCount: number
  version: number
  createdAt: UtcTimestamp
  cancelledAt: UtcTimestamp | null
}

export interface DiscountPackagePageDto {
  items: DiscountPackageDto[]
  nextCursor: string | null
}

export interface CreateDiscountPackageRequest {
  name: string
  type: DiscountTypeDto
  value: number
  currency?: string
}

export interface PatchDiscountPackageRequest {
  version: number
  name?: string
  value?: number
}

/** Booking's copy of a room: its price and the package on it. */
export interface RoomPolicyDto {
  roomId: ResourceId
  roomName: string
  branchName: string
  pricePerNight: Money
  packageId: ResourceId | null
}

export interface RoomPolicyPageDto {
  items: RoomPolicyDto[]
  nextCursor: string | null
}

export interface AssignRoomDiscountRequest {
  packageId: ResourceId | null
}
