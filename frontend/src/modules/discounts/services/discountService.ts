/** Discount calls. The only discounts code that knows their URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import type {
  AssignRoomDiscountRequest,
  CreateDiscountPackageRequest,
  DiscountPackageDto,
  PatchDiscountPackageRequest,
  RoomPolicyDto,
} from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { http, isApiError } from '@/shared/http'

import { PackageConflict } from '../errors'
import type { DiscountPackage, PackageDraft, RoomPolicy } from '../types'
import { isPackageDto, toPackage, toRoomPolicy } from './mappers'

const PAGE = 50
const MAX_PAGES = 10

/** Wire field → form field, and refusals the form explains. */
const packageRejections: RejectionRules = {
  fieldNames: { value: 'percent' },
  codes: { NAME_TAKEN: { field: 'name', message: 'A package with this name already exists.' } },
}

function toPackageError(error: unknown): unknown {
  if (isApiError(error) && error.isVersionConflict) return new PackageConflict(isPackageDto(error.current) ? toPackage(error.current) : null, { cause: error })
  return toFormRejection(error, packageRejections)
}

/** Every page of a short list (packages and rooms are tens, not thousands). */
async function readAll<T>(path: string, signal?: AbortSignal, query: Record<string, string> = {}): Promise<T[]> {
  const items: T[] = []
  let cursor: string | undefined
  for (let page = 0; page < MAX_PAGES; page += 1) {
    const result = await http.get<{ items: T[]; nextCursor: string | null }>(path, { query: { ...query, limit: PAGE, ...(cursor ? { cursor } : {}) }, signal })
    items.push(...result.items)
    if (!result.nextCursor) break
    cursor = result.nextCursor
  }
  return items
}

export const discountService = {
  /** Active and cancelled packages (PP-DISCOUNT-S01). */
  async listPackages(signal?: AbortSignal): Promise<DiscountPackage[]> {
    return (await readAll<DiscountPackageDto>(endpoints.discounts.packages, signal)).map(toPackage)
  },

  async createPackage(draft: PackageDraft): Promise<DiscountPackage> {
    const body: CreateDiscountPackageRequest = { name: draft.name.trim(), type: 'PERCENT', value: draft.percent }
    try {
      return toPackage(await http.post<DiscountPackageDto>(endpoints.discounts.packages, body))
    } catch (error) {
      throw toPackageError(error)
    }
  },

  /** New quotes use the change; bookings already made keep their price. */
  async updatePackage(id: string, draft: PackageDraft, version: number): Promise<DiscountPackage> {
    const body: PatchDiscountPackageRequest = { version, name: draft.name.trim(), value: draft.percent }
    try {
      return toPackage(await http.patch<DiscountPackageDto>(endpoints.discounts.package(id), body))
    } catch (error) {
      throw toPackageError(error)
    }
  },

  /** Ends the programme; rooms on it go back to full price. Safe to repeat. */
  async cancelPackage(id: string): Promise<DiscountPackage> {
    return toPackage(await http.post<DiscountPackageDto>(endpoints.discounts.cancel(id), undefined, { idempotent: true }))
  },

  /** Every room with its price and current package. */
  async listRoomPolicies(signal?: AbortSignal): Promise<RoomPolicy[]> {
    return (await readAll<RoomPolicyDto>(endpoints.discounts.roomPolicies, signal)).map(toRoomPolicy)
  },

  /** One package per room: this replaces the room's current one; null takes it off. Safe to repeat. */
  async assignPackage(roomId: string, packageId: string | null): Promise<RoomPolicy> {
    const body: AssignRoomDiscountRequest = { packageId }
    try {
      return toRoomPolicy(await http.put<RoomPolicyDto>(endpoints.discounts.roomPolicy(roomId), body, { idempotent: true }))
    } catch (error) {
      throw toFormRejection(error, { fieldNames: { packageId: 'package' }, codes: { PACKAGE_CANCELLED: { field: 'package', message: 'That package was cancelled. Choose another.' } } })
    }
  },
}
