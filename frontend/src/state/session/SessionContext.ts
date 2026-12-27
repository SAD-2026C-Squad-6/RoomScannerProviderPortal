import { createContext } from 'react'

import type { SessionEndReason, SessionGrant, SessionState, SessionUser } from './types'

export interface SessionActions {
  /** After login, SSO exchange or a successful silent refresh at start-up. */
  startSession: (grant: SessionGrant) => void
  /** At start-up, when the silent refresh finds no valid refresh cookie. */
  markRestoreFailed: () => void
  /** Clears the token and user. Call once the server has ended the session. */
  endSession: (reason?: SessionEndReason) => void
  /** Keeps the session in step with profile edits or a PMS entitlement change. */
  updateUser: (changes: Partial<Omit<SessionUser, 'id'>>) => void
}

/*
 * State and actions are split into two contexts so components that only dispatch
 * (e.g. a logout button) do not re-render when the session state changes.
 */
export const SessionStateContext = createContext<SessionState | null>(null)
export const SessionActionsContext = createContext<SessionActions | null>(null)
