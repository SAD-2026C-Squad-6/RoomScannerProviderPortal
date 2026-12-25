import { useCallback, useState } from 'react'

import { useSessionActions } from '@/state'

import { authService } from '../services'

/** Signs out on the server, then locally even if the server call fails (context §6.2). */
export function useLogout() {
  const { endSession } = useSessionActions()
  const [pending, setPending] = useState(false)

  const logout = useCallback(async () => {
    setPending(true)
    try {
      await authService.logout()
    } catch {
      // The local session ends regardless; the refresh cookie expires on its own.
    } finally {
      setPending(false)
      endSession('logout')
    }
  }, [endSession])

  return { logout, pending }
}
