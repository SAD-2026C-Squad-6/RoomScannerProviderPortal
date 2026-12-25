import { useState } from 'react'

import { useForm } from '@/headless'
import { FormRejection, toSubmitFailure } from '@/shared/errors'
import { useSessionActions } from '@/state'

import { googleAuthService } from '../services'
import { businessDetailsValidators, countryPatch, emptyBusinessDetails, toBusinessDetails, type BusinessDetailsValues } from './businessDetails'

/**
 * Finish a Google sign-up with the details Google doesn't give (PP-REG-U02). No password and no
 * email check: Google vouches for the email.
 */
export function useCompleteGoogleSignup() {
  const { startSession } = useSessionActions()
  const [signup] = useState(() => googleAuthService.pendingSignup())
  const [expired, setExpired] = useState(false)

  const form = useForm<BusinessDetailsValues>({
    initialValues: emptyBusinessDetails,
    idPrefix: 'google-signup',
    validators: businessDetailsValidators<BusinessDetailsValues>(),
    onSubmit: async (values) => {
      if (!signup) return
      try {
        startSession(await googleAuthService.completeSignup(signup.ticket, toBusinessDetails(values)))
      } catch (error) {
        if (error instanceof FormRejection && error.reason === 'expired') setExpired(true)
        throw error
      }
    },
    mapError: (error) => toSubmitFailure(error, { subject: 'account' }),
  })

  const { values, setValues } = form
  return {
    form,
    /** Null when there is no sign-up waiting on this tab (opened directly, or the ticket ran out). */
    email: signup && !expired ? signup.email : null,
    setCountry: (country: string | null) => setValues(countryPatch(values, country)),
    cancel: () => googleAuthService.cancelSignup(),
  }
}
