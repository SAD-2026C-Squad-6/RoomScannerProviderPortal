import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { Button, buttonStyles } from '@/ui'

import { useResendActivation } from '../../hooks'
import { authCardStyles } from '../authCard.styles'

export interface CheckEmailProps {
  /** Where the link went; unknown when the page is opened directly. */
  email: string | null
}

/** After sign-up: the account waits for email confirmation before password sign-in (PP-REG-S03). */
export function CheckEmail({ email }: CheckEmailProps) {
  const { state, resend } = useResendActivation(email)
  return (
    <section aria-labelledby="check-email-title" className={authCardStyles.card}>
      <h2 id="check-email-title" className={authCardStyles.title}>
        Check your email
      </h2>
      <p role="status" className="m-0 text-body leading-normal">
        {email ? (
          <>
            We sent a link to <strong>{email}</strong>. Open it to confirm your email, then sign in.
          </>
        ) : (
          'We sent a link to the email you signed up with. Open it to confirm your email, then sign in.'
        )}
      </p>
      <Link to={paths.login} className={buttonStyles({ size: 'xl' })}>
        Go to sign in
      </Link>
      {email && (
        <div className="flex flex-col gap-2">
          <Button variant="secondary" onClick={() => void resend()} loading={state === 'sending'} loadingText="Sending…" disabled={state === 'sent'}>
            {state === 'sent' ? 'Link sent again' : 'Send the link again'}
          </Button>
          <p role="status" className="m-0 text-meta text-ink-3">
            {state === 'sent' && 'Sent. It can take a few minutes; check your spam folder too.'}
            {state === 'failed' && 'The link couldn’t be sent. Try again in a minute.'}
          </p>
        </div>
      )}
      <p className={authCardStyles.footer}>
        Wrong email? <Link to={paths.register}>Create the account again</Link> with the right one and a different phone number.
      </p>
    </section>
  )
}
