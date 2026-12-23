import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'

import { paths } from '@/config/routes'
import { useAuthSession } from '@/modules/auth'

import { safeReturnTo, type ReturnToState } from './returnTo'

/** Signed-in pages: anyone else goes to sign-in and comes back here afterwards. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuthSession()
  const location = useLocation()
  if (!isAuthenticated) {
    const state: ReturnToState = { returnTo: `${location.pathname}${location.search}${location.hash}` }
    return <Navigate to={paths.login} replace state={state} />
  }
  return <>{children}</>
}

/** Sign-in and sign-up pages: a signed-in user goes on to where they were heading. */
export function GuestOnly({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuthSession()
  const location = useLocation()
  if (isAuthenticated) return <Navigate to={safeReturnTo((location.state as ReturnToState | null)?.returnTo)} replace />
  return <>{children}</>
}
