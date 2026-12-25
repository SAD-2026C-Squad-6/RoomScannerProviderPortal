import { useCallback, useState } from 'react'

import { authService } from '../services'

export type ResendState = 'idle' | 'sending' | 'sent' | 'failed'

/** "Send the link again" for an account waiting for email confirmation (PP-REG-S03). */
export function useResendActivation(email: string | null | undefined) {
  const [state, setState] = useState<ResendState>('idle')
  const resend = useCallback(async () => {
    if (!email) return
    setState('sending')
    try {
      await authService.resendActivation(email)
      setState('sent')
    } catch {
      setState('failed')
    }
  }, [email])
  return { state, resend }
}
