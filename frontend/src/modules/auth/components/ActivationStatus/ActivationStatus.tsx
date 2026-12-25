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
    case 'used':
      return (
        <PageMessage titleAs="h1" eyebrow="Link already used" title="Your email is probably confirmed already" actions={signIn}>
          Each link works once. Try signing in; if it says to confirm your email first, send a new link from there.
        </PageMessage>
      )
    case 'expired':
      return (
        <PageMessage titleAs="h1" eyebrow="Link expired" title="This link has expired">
          <p className="m-0 mb-4">Links stop working after a while to keep your account safe. Get a new one below.</p>
          <SendNewLinkForm />
        </PageMessage>
      )
    case 'invalid':
      return (
        <PageMessage titleAs="h1" eyebrow="Link not recognised" title="This link doesn’t work">
          <p className="m-0 mb-4">
            It may have been cut short. Open the link from the email again, or copy all of it into the address bar. You can also get a new one.
          </p>
          <SendNewLinkForm />
        </PageMessage>
      )
    default:
      return error ? <ErrorPage error={error} onRetry={retry} retrying={retrying} /> : null
  }
}
