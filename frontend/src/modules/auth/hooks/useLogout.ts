import { useCallback, useState } from 'react'

import { useSessionActions } from '@/state'

import { authService } from '../services'

/**
 * Signs out on the server, then locally. If the server can't end the session, the host stays
 * signed in and is told: the refresh cookie would sign them back in on the next reload.
 */
export function useLogout() {
  const { endSession } = useSessionActions()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const logout = useCallback(async () => {
    setPending(true)
    setError(null)
    try {
      await authService.logout()
      endSession('logout')
    } catch {
      setError('Couldn’t sign you out. Try again.')
    } finally {
      setPending(false)
    }
  }, [endSession])

  return { logout, pending, error }
}
