import { useCallback, useEffect, useRef, useState } from 'react'

import { toUserError, type UserError } from '@/shared/errors'
import { useSessionActions, useSessionState } from '@/state'

import { authService } from '../services'

/**
 * Runs once on start-up while the session is "restoring": a valid refresh cookie signs the user
 * back in; a refused one (400/401/403) means signed out. Anything else (gateway down, offline)
 * is shown with a retry instead of sending the user to the sign-in page.
 */
export function useRestoreSession() {
  const { status } = useSessionState()
  const { startSession, markRestoreFailed } = useSessionActions()
  const [error, setError] = useState<UserError | null>(null)
  const [attempt, setAttempt] = useState(0)
  const started = useRef(-1)

  useEffect(() => {
    if (status !== 'restoring' || started.current === attempt) return
    started.current = attempt
    authService.restoreSession().then(
      (session) => (session ? startSession(session) : markRestoreFailed()),
      (failure: unknown) => setError(toUserError(failure)),
    )
  }, [attempt, markRestoreFailed, startSession, status])

  const retry = useCallback(() => {
    setError(null)
    setAttempt((count) => count + 1)
  }, [])

  return { restoring: status === 'restoring' && !error, error, retry }
}
