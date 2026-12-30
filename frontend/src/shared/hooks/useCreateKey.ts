import { useState } from 'react'

import { makeRequestKey } from '@/utils/requestKey'

/**
 * One random key for as long as an "add" form is open, sent with its create as `Idempotency-Key`.
 * Saving again after a lost reply sends the same key, so the Catalogue answers with what it already
 * saved instead of adding it twice. The next time the form opens it gets a new key.
 */
export function useCreateKey(): string {
  const [key] = useState(makeRequestKey)
  return key
}
