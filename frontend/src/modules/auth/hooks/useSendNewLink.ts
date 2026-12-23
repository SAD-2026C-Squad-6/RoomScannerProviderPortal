import { useState } from 'react'

import { useForm } from '@/headless'
import { toSubmitFailure } from '@/shared/errors'
import { validateEmail } from '@/utils/validation'

import { authService } from '../services'

/** Asks for the sign-up email and sends a new activation link, e.g. after a link expired. */
export function useSendNewLink() {
  const [sentTo, setSentTo] = useState<string | null>(null)
  const form = useForm<{ email: string }>({
    initialValues: { email: '' },
    idPrefix: 'new-link',
    validators: { email: validateEmail },
    onSubmit: async ({ email }) => {
      await authService.resendActivation(email.trim())
      setSentTo(email.trim())
    },
    mapError: (error) => toSubmitFailure(error),
  })
  return { form, sentTo }
}
