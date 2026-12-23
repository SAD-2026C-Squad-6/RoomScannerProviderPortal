/** Discount packages as the screens use them; the service maps Booking's DTOs to these. */
import type { MoneyValue } from '@/utils/money'

export type Money = MoneyValue

/** percent: a whole percent off; amount: money off each night. */
export type DiscountKind = 'percent' | 'amount'

/** A Premium-only discount programme (PP-DISCOUNT-S01). */
export interface DiscountPackage {
  id: string
  name: string
  kind: DiscountKind
  /** Percent, or minor units a night. */
  value: number
  /** For amount packages. */
  currency: string | null
  active: boolean
  roomCount: number
  version: number
  cancelledAt: string | null
}

/** A room as Booking prices it, with the package it's on. */
export interface RoomPolicy {
  roomId: string
  roomName: string
  branchName: string
  price: Money
  packageId: string | null
}

export interface PackageDraft {
  name: string
  percent: number
}
