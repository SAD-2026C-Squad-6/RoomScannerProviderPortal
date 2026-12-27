/**
 * The mock backend's state: a fresh copy of the seed, changed by handlers and reset between
 * tests (resetMockDb) or by reloading the page.
 */
import type { ArchivedRoom, BookingDetailDto, DiscountPackageDto, ListingBranch, PmsSubscriptionDto, ProfileDto, ProviderCategory, ProviderType } from '@/shared/contract'

import { seedBookings } from './data/bookings'
import { discountPackages } from './data/discounts'
import * as seed from './data/seed'

export interface MockDb {
  profile: ProfileDto
  branches: ListingBranch[]
  rooms: seed.MockRoom[]
  archivedRooms: ArchivedRoom[]
  pms: PmsSubscriptionDto
  bookings: BookingDetailDto[]
  discounts: DiscountPackageDto[]
  /** Failed sign-ins per identifier, for the lockout rule (PP-LOGIN-M02). */
  failedLogins: Map<string, number[]>
  /** Accounts registered in this session, waiting for activation. */
  pendingActivation: Set<string>
  nextId: number
}

function fresh(): MockDb {
  return {
    profile: structuredClone(seed.profile),
    branches: structuredClone(seed.branches),
    rooms: structuredClone(seed.rooms),
    archivedRooms: structuredClone(seed.archivedRooms),
    bookings: seedBookings(),
    discounts: structuredClone(discountPackages),
    pms: { status: 'NONE', periodStart: null, periodEnd: null, price: { amount: 20000, currency: 'USD' } },
    failedLogins: new Map(),
    pendingActivation: new Set(),
    nextId: 1,
  }
}

export let db: MockDb = fresh()

export function resetMockDb(): void {
  db = fresh()
}

export function newId(prefix: string): string {
  db.nextId += 1
  return `${prefix}-${Date.now().toString(36)}-${db.nextId}`
}

const categoryOf: Record<ProviderType, ProviderCategory> = { RESORT: 'Resort', HOTEL: 'Hotel', MOTEL_HOSTEL: 'Motel/Hostel', HOMESTAY: 'Homestay' }

/** The host's type of place in the Catalogue's words. */
export const hostCategory = () => categoryOf[db.profile.providerType ?? 'HOMESTAY']
