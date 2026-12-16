import type { SessionAction, SessionState } from './types'

export const initialSessionState: SessionState = {
  status: 'restoring',
  user: null,
  endReason: null,
}

/** Pure session reducer. The access token is deliberately not here (see sessionBridge). */
export function sessionReducer(state: SessionState, action: SessionAction): SessionState {
  switch (action.type) {
    case 'session/started':
      return { status: 'authenticated', user: action.user, endReason: null }

    case 'session/restoreFailed':
      // Only meaningful during start-up; never sign out a session that is already live.
      return state.status === 'restoring' ? { ...state, status: 'anonymous' } : state

    case 'session/ended':
      // Nobody was signed in (e.g. a 401 while restoring): settle as anonymous, but do not
      // claim a session "expired" that never existed.
      if (state.user === null) return state.status === 'anonymous' ? state : { ...state, status: 'anonymous' }
      return { status: 'anonymous', user: null, endReason: action.reason }

    case 'session/userUpdated':
      if (!state.user) return state
      return { ...state, user: { ...state.user, ...action.changes } }

    default:
      return state
  }
}
