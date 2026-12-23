import { useSession, useSessionActions } from '@/state'

/** The signed-in user and session status, for UI that can't read global state directly. */
export function useAuthSession() {
  const { status, user, endReason, isAuthenticated, isRestoring, isReceptionist } = useSession()
  return { status, user, endReason, isAuthenticated, isRestoring, isReceptionist }
}

/** Keeps the signed-in user's shown details in step after a profile change (header name, country). */
export function useUpdateSessionUser() {
  return useSessionActions().updateUser
}
