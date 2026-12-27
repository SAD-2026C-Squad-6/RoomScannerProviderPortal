/**
 * PMS plan calls (PP-PMS-S01). Account's names stay here and in the contract types.
 */
import { endpoints } from '@/config/endpoints'
import type { PmsCheckoutRequest, PmsCheckoutResponse, PmsSubscriptionDto } from '@/shared/contract'
import { http, isApiError } from '@/shared/http'

import { PmsAlreadyActive } from '../errors'
import type { PmsPlan, PmsPlanStatus } from '../types'

const statuses: Record<PmsSubscriptionDto['status'], PmsPlanStatus> = { NONE: 'none', ACTIVE: 'active', EXPIRED: 'expired' }

function toPlan(dto: PmsSubscriptionDto): PmsPlan {
  return {
    status: statuses[dto.status] ?? 'none',
    period: dto.periodStart && dto.periodEnd ? { start: dto.periodStart, end: dto.periodEnd } : null,
    price: dto.price,
  }
}

export const pmsService = {
  async getPlan(signal?: AbortSignal): Promise<PmsPlan> {
    return toPlan(await http.get<PmsSubscriptionDto>(endpoints.account.pmsSubscription, { signal }))
  },

  /**
   * Creates Stripe's payment page and returns its address. The plan turns active only once
   * Account hears from Stripe, so the return page polls getPlan.
   */
  async startCheckout(returnUrl: string): Promise<string> {
    const body: PmsCheckoutRequest = { returnUrl }
    try {
      return (await http.post<PmsCheckoutResponse>(endpoints.account.pmsCheckout, body)).checkoutUrl
    } catch (error) {
      if (isApiError(error) && error.isConflict) throw new PmsAlreadyActive({ cause: error })
      throw error
    }
  },
}
