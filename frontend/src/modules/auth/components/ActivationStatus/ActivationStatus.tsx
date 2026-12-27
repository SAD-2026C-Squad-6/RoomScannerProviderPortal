import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { ErrorPage } from '@/headless'
import { buttonStyles, PageMessage, Spinner } from '@/ui'

import { useActivation } from '../../hooks'
import { SendNewLinkForm } from './SendNewLinkForm'

export interface ActivationStatusProps {
  /** From the link in the email; null when the link was cut short. */
  token: string | null
}

const signIn = (
  <Link to={paths.login} className={buttonStyles({ size: 'lg' })}>
    Go to sign in
  </Link>
)

/** Opening the email link confirms the account; password sign-in works only after this (PP-REG-S03). */
export function ActivationStatus({ token }: ActivationStatusProps) {
  const { state, error, retry, retrying } = useActivation(token)

  switch (state) {
    case 'activating':
      return (
        <PageMessage titleAs="h1" title="Confirming your email…">
          <span className="inline-flex items-center gap-2" role="status">
            <Spinner size={18} /> This takes a moment.
          </span>
        </PageMessage>
      )
    case 'activated':
      return (
        <PageMessage titleAs="h1" eyebrow="Email confirmed" tone="success" title="Your account is ready" actions={signIn}>
          Sign in with your email or phone and password to set up your rooms.
        </PageMessage>
      )
    case 'invalid':
      return (
        <PageMessage titleAs="h1" eyebrow="Link not accepted" title="This link doesn’t work">
          <p className="m-0 mb-4">It may have expired, or been cut short. Open the link from the email again, or get a new one below.</p>
          <SendNewLinkForm />
          <p className="mt-4 mb-0">
            Confirmed your email already? <Link to={paths.login}>Sign in</Link>
          </p>
        </PageMessage>
      )
    default:
      return error ? <ErrorPage error={error} onRetry={retry} retrying={retrying} /> : null
  }
}
