import { useEffect, useMemo, useReducer, type ReactNode } from 'react'

import { sessionBridge } from './sessionBridge'
import { SessionActionsContext, SessionStateContext, type SessionActions } from './SessionContext'
import { initialSessionState, sessionReducer } from './sessionReducer'
import type { SessionState } from './types'

interface SessionProviderProps {
  children: ReactNode
  /** Tests and stories can start signed in or signed out. */
  initialState?: SessionState
}

export function SessionProvider({ children, initialState = initialSessionState }: SessionProviderProps) {
  const [state, dispatch] = useReducer(sessionReducer, initialState)

  // The token is written to the bridge before dispatching, so a request fired straight after
  // startSession (e.g. loading the dashboard) already carries it.
  const actions = useMemo<SessionActions>(
    () => ({
      startSession: ({ accessToken, expiresIn, user }) => {
        sessionBridge.setAccessToken(accessToken, expiresIn)
        dispatch({ type: 'session/started', user })
      },
      markRestoreFailed: () => dispatch({ type: 'session/restoreFailed' }),
      endSession: (reason = 'logout') => {
        sessionBridge.clearAccessToken()
        dispatch({ type: 'session/ended', reason })
      },
      updateUser: (changes) => dispatch({ type: 'session/userUpdated', changes }),
    }),
    [],
  )

  // The HTTP library reports a failed refresh through the bridge.
  useEffect(
    () =>
      sessionBridge.subscribe((event) => {
        if (event.type === 'expired') dispatch({ type: 'session/ended', reason: 'expired' })
      }),
    [],
  )

  return (
    <SessionActionsContext.Provider value={actions}>
      <SessionStateContext.Provider value={state}>{children}</SessionStateContext.Provider>
    </SessionActionsContext.Provider>
  )
}
