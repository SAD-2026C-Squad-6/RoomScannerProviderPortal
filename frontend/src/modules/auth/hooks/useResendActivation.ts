import { useCallback, useState } from 'react'

import { authService } from '../services'

export type ResendState = 'idle' | 'sending' | 'sent' | 'failed'

/** "Send the link again" for an account waiting for email confirmation, by its email or phone (PP-REG-S03). */
export function useResendActivation(identifier: string | null | undefined) {
  const [last, setLast] = useState<{ identifier: string; state: ResendState } | null>(null)
  const resend = useCallback(async () => {
    if (!identifier) return
    const show = (state: ResendState) => setLast((current) => (current?.identifier === identifier ? { identifier, state } : current))
    setLast({ identifier, state: 'sending' })
    try {
      await authService.resendActivation(identifier)
      show('sent')
    } catch {
      show('failed')
    }
  }, [identifier])
  // A link sent for one account says nothing about the next one.
  const state = last && last.identifier === identifier ? last.state : 'idle'
  return { state, resend }
}
