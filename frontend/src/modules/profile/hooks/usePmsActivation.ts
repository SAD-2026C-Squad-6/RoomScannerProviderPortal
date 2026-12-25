import { useEffect, useState } from 'react'

import { useUpdateSessionUser } from '@/modules/auth'
import { useApiQuery } from '@/shared/hooks'

import { pmsService } from '../services'
import type { PmsPlan } from '../types'
import { profileKeys } from './keys'

export type PmsActivationPhase = 'confirming' | 'active' | 'slow' | 'cancelled'

export interface UsePmsActivationOptions {
  /** What the payment page said when it sent the host back. */
  outcome: 'success' | 'cancelled'
  intervalMs?: number
  /** Checks before saying it is taking longer than usual. */
  attempts?: number
}

/**
 * After the payment page: the plan turns active only once Account hears from the payment
 * provider, so read it until it does (PP-PMS-S01). The session learns the entitlement at once.
 */
export function usePmsActivation({ outcome, intervalMs = 2000, attempts = 15 }: UsePmsActivationOptions): { phase: PmsActivationPhase; plan: PmsPlan | undefined } {
  const paid = outcome === 'success'
  const plan = useApiQuery(profileKeys.pms, (signal) => pmsService.getPlan(signal), { subject: 'plan', enabled: paid })
  const [checks, setChecks] = useState(0)
  const updateSessionUser = useUpdateSessionUser()
  const active = plan.data?.status === 'active'
  const { fetching, refetch } = plan

  useEffect(() => {
    if (!paid || active || fetching || checks >= attempts) return
    const timer = setTimeout(() => {
      setChecks((count) => count + 1)
      refetch()
    }, intervalMs)
    return () => clearTimeout(timer)
  }, [paid, active, fetching, checks, attempts, intervalMs, refetch])

  useEffect(() => {
    if (active) updateSessionUser({ pmsEntitled: true })
  }, [active, updateSessionUser])

  const phase: PmsActivationPhase = !paid ? 'cancelled' : active ? 'active' : checks >= attempts ? 'slow' : 'confirming'
  return { phase, plan: plan.data }
}
