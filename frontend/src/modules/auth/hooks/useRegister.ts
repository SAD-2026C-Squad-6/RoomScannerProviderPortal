import { useMemo, useState } from 'react'

import { useForm } from '@/headless'
import { FormRejection, toSubmitFailure } from '@/shared/errors'
import { passwordChecks, validateEmail, validatePassword, validateRepeatPassword } from '@/utils/validation'

import { authService } from '../services'
import { businessDetailsValidators, countryPatch, emptyBusinessDetails, toBusinessDetails, type BusinessDetailsValues } from './businessDetails'

export interface RegisterValues extends BusinessDetailsValues {
  email: string
  password: string
  repeatPassword: string
}

interface UseRegisterOptions {
  /** After the account is created, with the email the activation link went to. */
  onRegistered: (email: string) => void
}

/**
 * Host sign-up (PP-REG-S01–S04, M01–M03): the same rules as the backend, checked before sending,
 * and the server's refusals shown on their fields.
 */
export function useRegister({ onRegistered }: UseRegisterOptions) {
  const [takenEmail, setTakenEmail] = useState<string | null>(null)

  const form = useForm<RegisterValues>({
    initialValues: { ...emptyBusinessDetails, email: '', password: '', repeatPassword: '' },
    idPrefix: 'register',
    validators: {
      ...businessDetailsValidators<RegisterValues>(),
      email: validateEmail,
      password: validatePassword,
      repeatPassword: (value, values) => validateRepeatPassword(value, values.password),
    },
    onSubmit: async (values) => {
      setTakenEmail(null)
      const email = values.email.trim()
      let registeredEmail: string
      try {
        registeredEmail = await authService.register({ ...toBusinessDetails(values), email, password: values.password })
      } catch (error) {
        if (error instanceof FormRejection && error.reason === 'email-taken') setTakenEmail(email.toLowerCase())
        throw error
      }
      onRegistered(registeredEmail)
    },
    mapError: (error) => toSubmitFailure(error, { subject: 'account' }),
  })

  const { values, setValues } = form
  const passwordRules = useMemo(() => passwordChecks(values.password), [values.password])

  return {
    form,
    passwordRules,
    setCountry: (country: string | null) => setValues(countryPatch(values, country)),
    /** The email was refused as already registered (PP-REG-S02): offer sign-in. */
    emailTaken: takenEmail !== null && takenEmail === values.email.trim().toLowerCase(),
  }
}
