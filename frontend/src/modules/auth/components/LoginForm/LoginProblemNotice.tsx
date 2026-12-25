import { Button, Notice } from '@/ui'

import type { LoginProblem } from '../../hooks'

interface Props {
  problem: LoginProblem
  lockSeconds: number
  resend: 'idle' | 'sending' | 'sent' | 'failed'
  onResend: () => void
}

function seconds(value: number) {
  return value === 1 ? '1 second' : `${value} seconds`
}

/** One message per failure, so the host knows what happened and what to do (Sign-in errors artboard). */
export function LoginProblemNotice({ problem, lockSeconds, resend, onResend }: Props) {
  switch (problem.reason) {
    case 'invalid':
      return (
        <Notice tone="error">
          <strong>That email or phone and password don’t match.</strong>{' '}
          {problem.triesLeft !== undefined && problem.triesLeft < 5 && `${problem.triesLeft} of 5 tries left before sign-in pauses.`}
        </Notice>
      )
    case 'locked':
      return (
        <Notice tone="warning">
          <strong>Too many tries.</strong> Sign-in is paused for {seconds(lockSeconds)} to keep your account safe.
        </Notice>
      )
    case 'rate-limited':
      return (
        <Notice tone="warning">
          <strong>Too many requests.</strong> Wait {seconds(lockSeconds)} and try again.
        </Notice>
      )
    case 'inactive':
      return (
        <Notice
          tone="warning"
          actions={
            problem.email && (
              <Button variant="secondary" size="sm" onClick={onResend} loading={resend === 'sending'} loadingText="Sending…" disabled={resend === 'sent'}>
                {resend === 'sent' ? 'Link sent' : 'Send the link again'}
              </Button>
            )
          }
        >
          <strong>Confirm your email first.</strong> We sent a link to {problem.email ?? 'your email'} when you signed up.
          {resend === 'failed' && ' The link couldn’t be sent. Try again in a minute.'}
        </Notice>
      )
    case 'sso':
      return (
        <Notice tone="info" role="alert">
          <strong>This account signs in with Google.</strong> Use Continue with Google instead of a password.
        </Notice>
      )
    case 'unavailable':
      // PP-LOGIN-U06: not the host's mistake, so not red, and nothing was checked.
      return (
        <Notice tone="info" role="alert">
          <strong>Sign-in isn’t working right now.</strong> Your details weren’t checked, and your bookings and rooms are safe. Try again in a few
          minutes.
        </Notice>
      )
    case 'offline':
      return (
        <Notice tone="info" role="alert">
          <strong>Can’t reach RoomScanner.</strong> Check your connection and try again.
        </Notice>
      )
    default:
      return (
        <Notice tone="error">
          <strong>Sign-in didn’t work.</strong> Try again.
        </Notice>
      )
  }
}
