import { useContext } from 'react'

import { SessionActionsContext, SessionStateContext } from './SessionContext'

/** Session state only. Re-renders when the session changes. */
export function useSessionState() {
  const state = useContext(SessionStateContext)
  if (!state) throw new Error('useSessionState must be used inside <SessionProvider>.')
  return state
}

/** Session actions only. Stable across renders, so it never causes a re-render. */
export function useSessionActions() {
  const actions = useContext(SessionActionsContext)
  if (!actions) throw new Error('useSessionActions must be used inside <SessionProvider>.')
  return actions
}

/** State plus actions, with derived flags. */
export function useSession() {
  const state = useSessionState()
  const actions = useSessionActions()
  return {
    ...state,
    ...actions,
    isAuthenticated: state.status === 'authenticated',
    isRestoring: state.status === 'restoring',
    isReceptionist: state.user?.role === 'RECEPTIONIST',
  }
}
