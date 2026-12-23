import { useMemo, useState } from 'react'

import { dialCodes, findCountry } from '@/config/countries'
import { useForm } from '@/headless'
import { FormRejection, toSubmitFailure } from '@/shared/errors'
import { passwordChecks, toE164, validateEmail, validatePassword, validatePhone, validateRepeatPassword, validateRequired } from '@/utils/validation'

import { authService } from '../services'

export interface RegisterValues {
  companyName: string
  /** Country of residence, ISO code (PP-REG-S04); not tied to the phone code or branch countries. */
  country: string | null
  /** ISO code of the country whose dial code the phone uses. */
  dialCountry: string | null
  phoneNumber: string
  address: string
  email: string
  password: string
  repeatPassword: string
}

const initialValues: RegisterValues = {
  companyName: '',
  country: null,
  dialCountry: null,
  phoneNumber: '',
  address: '',
  email: '',
  password: '',
  repeatPassword: '',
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
    initialValues,
    idPrefix: 'register',
    validators: {
      companyName: (value) => validateRequired(value, 'Enter your business name.'),
      country: (value) => (value ? null : 'Choose your country of residence.'),
      phoneNumber: (value, values) => validatePhone(findCountry(values.dialCountry)?.dialCode, value, dialCodes),
      address: (value) => validateRequired(value, 'Enter your business address.'),
      email: validateEmail,
      password: validatePassword,
      repeatPassword: (value, values) => validateRepeatPassword(value, values.password),
    },
    onSubmit: async (values) => {
      setTakenEmail(null)
      const email = values.email.trim()
      let registeredEmail: string
      try {
        registeredEmail = await authService.register({
          email,
          phone: toE164(findCountry(values.dialCountry)!.dialCode, values.phoneNumber),
          countryOfResidence: values.country!,
          companyName: values.companyName.trim(),
          address: values.address.trim(),
          password: values.password,
        })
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

  /** Country of residence also suggests the phone's dial code, until one is picked. */
  const setCountry = (country: string | null) => setValues(values.dialCountry ? { country } : { country, dialCountry: country })

  return {
    form,
    passwordRules,
    setCountry,
    /** The email was refused as already registered (PP-REG-S02): offer sign-in. */
    emailTaken: takenEmail !== null && takenEmail === values.email.trim().toLowerCase(),
  }
}
