import { Suspense } from 'react'
import { Outlet } from 'react-router-dom'

import { useAuthSession, useLogout } from '@/modules/auth'
import { usePendingBookingCount } from '@/modules/bookings'
import { Skeleton } from '@/ui'

import { RequireAuth } from '../guards'
import { AppShell } from '../shell'

export function PageFallback() {
  return (
    <div aria-busy="true" aria-label="Loading page" className="flex flex-col gap-4">
      <Skeleton className="h-12 w-64 rounded-panel" />
      <Skeleton className="h-40 rounded-card" />
    </div>
  )
}

function SignedInShell() {
  const { user } = useAuthSession()
  const { logout, pending } = useLogout()
  const pendingBookings = usePendingBookingCount()
  return (
    <AppShell businessName={user?.companyName ?? 'Your business'} counts={{ pendingBookings }} onSignOut={() => void logout()} signingOut={pending}>
      <Suspense fallback={<PageFallback />}>
        <Outlet />
      </Suspense>
    </AppShell>
  )
}

/** Every signed-in page: guarded, inside the app shell. */
export function AppLayout() {
  return (
    <RequireAuth>
      <SignedInShell />
    </RequireAuth>
  )
}
