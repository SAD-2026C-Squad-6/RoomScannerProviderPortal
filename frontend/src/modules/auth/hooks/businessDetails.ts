import { dialCodes, findCountry } from '@/config/countries'
import type { FormValidators } from '@/headless'
import { phoneDigits, validatePhone, validateRequired } from '@/utils/validation'

import type { BusinessDetails } from '../types'

/** The business-detail fields as a form holds them. */
export interface BusinessDetailsValues {
  companyName: string
  /** Country of residence, ISO code (PP-REG-S04); not tied to the phone code or branch countries. */
  country: string | null
  /** ISO code of the country whose dial code the phone uses. */
  dialCountry: string | null
  phoneNumber: string
  address: string
}

export const emptyBusinessDetails: BusinessDetailsValues = { companyName: '', country: null, dialCountry: null, phoneNumber: '', address: '' }

/** Same rules for sign-up and Google sign-up (PP-REG-M03, U02). */
export function businessDetailsValidators<V extends BusinessDetailsValues>(): FormValidators<V> {
  return {
    companyName: (value: string) => validateRequired(value, 'Enter your business name.'),
    country: (value: string | null) => (value ? null : 'Choose your country of residence.'),
    phoneNumber: (value: string, values: V) => validatePhone(findCountry(values.dialCountry)?.dialCode, value, dialCodes),
    address: (value: string) => validateRequired(value, 'Enter your business address.'),
  } as FormValidators<V>
}

/** Call after validation passed. */
export function toBusinessDetails(values: BusinessDetailsValues): BusinessDetails {
  return {
    companyName: values.companyName.trim(),
    countryOfResidence: values.country!,
    phone: { dialCode: findCountry(values.dialCountry)!.dialCode, number: phoneDigits(values.phoneNumber) },
    address: values.address.trim(),
  }
}

/** Country of residence also suggests the phone's dial code, until one is picked. */
export function countryPatch(values: BusinessDetailsValues, country: string | null): Partial<BusinessDetailsValues> {
  return values.dialCountry ? { country } : { country, dialCountry: country }
}
