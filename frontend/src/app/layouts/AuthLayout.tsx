import { Suspense } from 'react'
import { Link, Outlet, useLocation } from 'react-router-dom'

import { paths } from '@/config/routes'
import { Logo } from '@/ui'

import { GuestOnly } from '../guards'
import { PageFallback } from './AppLayout'

/** Sign-in, sign-up and activation pages (design "Sign in" and "Create account"). */
export function AuthLayout({ guestOnly = true }: { guestOnly?: boolean }) {
  const { pathname } = useLocation()
  const onRegister = pathname.startsWith(paths.register)
  const content = (
    <div className="flex min-h-svh flex-col gap-10 bg-paper px-[clamp(16px,4vw,48px)] pt-5 pb-10 text-ink">
      <header className="mx-auto flex w-full max-w-page flex-wrap items-center justify-between gap-4">
        <Link to={paths.login} className="text-ink no-underline" aria-label="RoomScanner for hosts, sign in">
          <Logo wordmark="RoomScanner for hosts" />
        </Link>
        <p className="m-0 text-sm">
          {onRegister ? (
            <>
              Already have an account? <Link to={paths.login} className="font-semibold">Sign in</Link>
            </>
          ) : (
            <>
              New to RoomScanner? <Link to={paths.register} className="font-semibold">Create a host account</Link>
            </>
          )}
        </p>
      </header>
      <main id="main" className="mx-auto flex w-full max-w-page flex-1 flex-col">
        <Suspense fallback={<PageFallback />}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  )
  return guestOnly ? <GuestOnly>{content}</GuestOnly> : content
}
