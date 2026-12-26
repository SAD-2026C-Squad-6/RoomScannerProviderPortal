/**
 * Registration rules shared by sign-up, Google sign-up and profile edits (PP-REG-M01–M03).
 * Each check returns a message for the field, or null when the value is fine.
 */

export interface PasswordCheck {
  id: 'length' | 'uppercase' | 'number' | 'symbol'
  label: string
  met: boolean
}

const passwordTests: ReadonlyArray<[PasswordCheck['id'], string, (value: string) => boolean]> = [
  ['length', 'At least 8 characters', (value) => value.length >= 8],
  ['uppercase', 'One capital letter', (value) => /[A-Z]/.test(value)],
  ['number', 'One number', (value) => /\d/.test(value)],
  // As Account counts them: a space or a letter like é is not a symbol.
  ['symbol', 'One symbol, like ! or #', (value) => /[^\p{L}\p{Nd}\s]/u.test(value)],
]

/** PP-REG-M01, one result per rule, for the live checklist under the password field. */
export function passwordChecks(password: string): PasswordCheck[] {
  return passwordTests.map(([id, label, test]) => ({ id, label, met: test(password) }))
}

export function validatePassword(password: string): string | null {
  if (!password) return 'Enter a password.'
  return passwordChecks(password).every((check) => check.met) ? null : 'The password needs every rule below.'
}

export function validateRepeatPassword(repeat: string, password: string): string | null {
  if (!repeat) return 'Enter the password again.'
  return repeat === password ? null : 'The two passwords do not match.'
}

/**
 * PP-REG-M02: fewer than 255 characters, exactly one @, local part and domain labels of letters,
 * digits, hyphens and underscores, and at least one dot in the domain. As the SRS says, this
 * rejects dots and plus signs in the local part.
 */
const EMAIL = /^[A-Za-z0-9_-]+@[A-Za-z0-9_-]+(\.[A-Za-z0-9_-]+)+$/

export function isValidEmail(email: string): boolean {
  return email.length < 255 && EMAIL.test(email)
}

export function validateEmail(email: string): string | null {
  const value = email.trim()
  if (!value) return 'Enter your email.'
  return isValidEmail(value) ? null : 'Enter an email like name@business.com, using only letters, numbers, - and _ before the @.'
}

/** Digits of a phone number as typed, without spaces, dashes, dots or brackets. */
export function phoneDigits(number: string): string {
  return number.replace(/[\s().-]/g, '')
}

/** PP-REG-M03: a known dial code, then 1 to 12 digits (fewer than 13). */
export function validatePhone(dialCode: string | null | undefined, number: string, knownDialCodes: ReadonlySet<string>): string | null {
  if (!dialCode || !knownDialCodes.has(dialCode)) return 'Choose a country code.'
  const digits = phoneDigits(number)
  if (!digits) return 'Enter your phone number.'
  if (!/^\d+$/.test(digits)) return 'Use digits only.'
  return digits.length <= 12 ? null : 'Enter up to 12 digits, without the country code.'
}

/** The phone as Google sign-up sends it: +<dial code><digits>. */
export function toE164(dialCode: string, number: string): string {
  return `${dialCode}${phoneDigits(number).replace(/^0+/, '')}`
}

export function validateRequired(value: string, message: string): string | null {
  return value.trim() ? null : message
}

/**
 * Splits "+84 912 345 678" into its dial code and digits, using the longest known dial code
 * (so +855 is Cambodia, not +85…). Null when it doesn't start with a known code.
 */
export function splitInternationalPhone(value: string, knownDialCodes: ReadonlySet<string>): { dialCode: string; number: string } | null {
  const compact = phoneDigits(value.trim())
  if (!/^\+\d+$/.test(compact)) return null
  for (let length = 4; length >= 2; length -= 1) {
    const dialCode = compact.slice(0, length)
    if (knownDialCodes.has(dialCode)) return { dialCode, number: compact.slice(length) }
  }
  return null
}

/** Sign-in accepts an email or a phone with its country code; this says which one was typed. */
export function identifierKind(value: string): 'EMAIL' | 'PHONE' {
  return /^[+\d(][\d\s().-]*$/.test(value.trim()) ? 'PHONE' : 'EMAIL'
}
