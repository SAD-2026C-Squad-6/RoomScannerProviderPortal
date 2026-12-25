import type { ReactNode } from 'react'

export interface DialCodeOption {
  /** ISO country code, so countries sharing a code (+1, +7, +44) stay distinct. */
  country: string
  countryName: string
  dialCode: string
}

export interface PhoneFieldProps {
  label: ReactNode
  /** ISO code of the country whose dial code is chosen. */
  country: string | null
  onCountryChange: (country: string | null) => void
  number: string
  onNumberChange: (number: string) => void
  onNumberBlur?: () => void
  options: readonly DialCodeOption[]
  error?: ReactNode
  hint?: ReactNode
  size?: 'md' | 'lg'
  /** Id of the number input, for focus after a failed submit. */
  id?: string
  disabled?: boolean
  placeholder?: string
  className?: string
}
