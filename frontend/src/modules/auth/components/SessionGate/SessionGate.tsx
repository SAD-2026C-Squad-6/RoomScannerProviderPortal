import type { ReactNode } from 'react'

import { ErrorPage } from '@/headless'
import { Logo, Spinner } from '@/ui'

import { useRestoreSession } from '../../hooks'

/**
 * Holds the app until the start-up sign-in check is done, so a signed-in user never sees a flash
 * of the sign-in page.
 */
export function SessionGate({ children }: { children: ReactNode }) {
  const { restoring, error, retry } = useRestoreSession()

  if (error) return <ErrorPage error={error} onRetry={retry} />
  if (restoring)
    return (
      <div className="flex min-h-svh flex-col items-center justify-center gap-5" role="status" aria-label="Checking your sign-in">
        <Logo />
        <Spinner size={22} />
      </div>
    )
  return <>{children}</>
}
