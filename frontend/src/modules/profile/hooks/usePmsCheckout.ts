import { useCallback } from 'react'

import { paths } from '@/config/routes'
import { invalidateQueries, useApiMutation } from '@/shared/hooks'

import { PmsAlreadyActive } from '../errors'
import { pmsService } from '../services'
import { profileKeys } from './keys'

export interface UsePmsCheckoutOptions {
  /** Send the host to the payment page (a full URL from the payment provider, or an app path). */
  onRedirect: (checkoutUrl: string) => void
}

/**
 * Starts paying for the PMS plan (PP-PMS-S01). If the plan turns out to be active already, the
 * plan is read again instead of paying twice.
 */
export function usePmsCheckout({ onRedirect }: UsePmsCheckoutOptions) {
  const start = useCallback(async () => {
    try {
      return await pmsService.startCheckout(new URL(paths.pmsReturn, window.location.origin).href)
    } catch (error) {
      if (!(error instanceof PmsAlreadyActive)) throw error
      invalidateQueries(profileKeys.pms)
      return null
    }
  }, [])
  const checkout = useApiMutation(start, {
    subject: 'plan',
    onSuccess: (url) => {
      if (url) onRedirect(url)
    },
  })
  return { checkout: checkout.mutate, pending: checkout.pending, error: checkout.error }
}
