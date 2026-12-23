import { useSession } from '@/state'

/** The signed-in user and session status, for UI that can't read global state directly. */
export function useAuthSession() {
  const { status, user, endReason, isAuthenticated, isRestoring, isReceptionist } = useSession()
  return { status, user, endReason, isAuthenticated, isRestoring, isReceptionist }
}
