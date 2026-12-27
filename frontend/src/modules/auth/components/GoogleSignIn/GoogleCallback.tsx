import { Link, Navigate } from 'react-router-dom'

import { paths } from '@/config/routes'
import { ErrorPage } from '@/headless'
import { buttonStyles, PageMessage, Spinner } from '@/ui'

import { useGoogleCallback } from '../../hooks'

export interface GoogleCallbackProps {
  code: string | null
  /** Google's ?error=, e.g. access_denied when the host backed out. */
  providerError: string | null
  /** The random value the website gave Google when the sign-in started. */
  returnedState: string | null
}

const tryAgain = (
  <Link to={paths.login} className={buttonStyles({ size: 'lg' })}>
    Back to sign in
  </Link>
)

/** The page Google returns to: signs the host in, or moves on to finish a new account. */
export function GoogleCallback({ code, providerError, returnedState }: GoogleCallbackProps) {
  const { state, returnTo, error, retry, retrying } = useGoogleCallback(code, providerError, returnedState)
  switch (state) {
    case 'working':
      return (
        <PageMessage titleAs="h1" title="Signing you in with Google…">
          <span className="inline-flex items-center gap-2" role="status">
            <Spinner size={18} /> This takes a moment.
          </span>
        </PageMessage>
      )
    case 'signed-in':
      return <Navigate to={returnTo} replace />
    case 'signup-required':
      return <Navigate to={paths.completeProfile} replace />
    case 'cancelled':
      return (
        <PageMessage titleAs="h1" eyebrow="Google sign-in" title="Google sign-in was cancelled" actions={tryAgain}>
          Nothing was changed. Sign in with Google again, or with your email or phone and password.
        </PageMessage>
      )
    case 'expired':
    case 'invalid':
      return (
        <PageMessage titleAs="h1" eyebrow="Google sign-in" title="That Google sign-in didn’t finish" actions={tryAgain}>
          It took too long or the page was opened twice. Start again from sign in.
        </PageMessage>
      )
    case 'email-taken':
      return (
        <PageMessage titleAs="h1" eyebrow="Google sign-in" title="This email already has an account" actions={tryAgain}>
          It was created with a password. Sign in with your email or phone and password instead.
        </PageMessage>
      )
    default:
      return error ? (
        <ErrorPage error={error} onRetry={retry} retrying={retrying} actions={tryAgain} />
      ) : (
        <PageMessage titleAs="h1" eyebrow="Google sign-in" title="Google couldn’t sign you in" actions={tryAgain}>
          Try again, or sign in with your email or phone and password.
        </PageMessage>
      )
  }
}
