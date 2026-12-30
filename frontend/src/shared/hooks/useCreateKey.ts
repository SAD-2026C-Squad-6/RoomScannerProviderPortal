import { useState } from 'react'

// Not crypto.randomUUID(): browsers only have that one on HTTPS and localhost
const makeKey = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('')

/**
 * One random key for as long as an "add" form is open, sent with its create as `Idempotency-Key`.
 * Saving again after a lost reply sends the same key, so the Catalogue answers with what it already
 * saved instead of adding it twice. The next time the form opens it gets a new key.
 */
export function useCreateKey(): string {
  const [key] = useState(makeKey)
  return key
}
