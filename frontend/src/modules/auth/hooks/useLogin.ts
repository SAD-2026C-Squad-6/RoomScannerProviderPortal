import { useCallback, useEffect, useRef, useState } from 'react'

import { dialCodes } from '@/config/countries'
import { accountSettings } from '@/config/limits'
import { useForm } from '@/headless'
import { toSubmitFailure } from '@/shared/errors'
import { useSessionActions, useSessionState } from '@/state'
import { identifierKind, splitInternationalPhone } from '@/utils/validation'

import { LoginFailure, type LoginFailureReason } from '../errors'
import { authService } from '../services'
import { useResendActivation } from './useResendActivation'

interface LoginValues {
  identifier: string
  password: string
}

export interface LoginProblem {
  reason: LoginFailureReason
  /** For "invalid": tries left before sign-in pauses (counted here as a hint; the server decides). */
  triesLeft?: number
  /** For "inactive": the email the link went to, when the host signed in with it. */
  email?: string
  /** For "inactive": the email or phone to send the link again for. */
  identifier?: string
}

function validateIdentifier(value: string): string | null {
  const trimmed = value.trim()
  if (!trimmed) return 'Enter your email or phone.'
  if (identifierKind(trimmed) === 'PHONE')
    return splitInternationalPhone(trimmed, dialCodes) ? null : 'Start a phone number with its country code, like +84 912 345 678.'
  return trimmed.includes('@') ? null : 'Enter an email like name@business.com.'
}

/** Seconds left to wait, counting down once a second. Call sync() when the wait is set. */
function useCountdown(until: number | null) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    if (until === null) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [until])
  const sync = useCallback(() => setNow(Date.now()), [])
  return { seconds: until === null ? 0 : Math.max(0, Math.ceil((until - now) / 1000)), sync }
}

/**
 * Sign-in form behaviour: validates, signs in, and turns each failure into a distinct problem
 * (wrong details, account locked, too many requests with a countdown, email not confirmed, service
 * down).
 */
export function useLogin() {
  const { startSession } = useSessionActions()
  const { endReason } = useSessionState()
  const [problem, setProblem] = useState<LoginProblem | null>(null)
  const [waitUntil, setWaitUntil] = useState<number | null>(null)
  const failures = useRef(new Map<string, { count: number; lastAt: number }>())
  const { seconds: waitSeconds, sync: syncClock } = useCountdown(waitUntil)
  const waiting = waitSeconds > 0

  const form = useForm<LoginValues>({
    initialValues: { identifier: '', password: '' },
    validators: {
      identifier: validateIdentifier,
      password: (value) => (value ? null : 'Enter your password.'),
    },
    onSubmit: async ({ identifier, password }) => {
      if (waiting) return
      setWaitUntil(null)
      setProblem(null)
      const trimmed = identifier.trim()
      const kind = identifierKind(trimmed)
      const phone = kind === 'PHONE' ? splitInternationalPhone(trimmed, dialCodes) : null
      const normalised = phone ? `${phone.dialCode}${phone.number}` : trimmed.toLowerCase()
      try {
        const session = await authService.login({ identifierType: kind, identifier: normalised, password })
        failures.current.delete(normalised)
        startSession(session)
      } catch (error) {
        if (!(error instanceof LoginFailure)) throw error
        if (error.reason === 'invalid') {
          const now = Date.now()
          const last = failures.current.get(normalised)
          const forgotten = !last || now - last.lastAt >= accountSettings.signInTryWindowSeconds * 1000
          const count = forgotten ? 1 : last.count + 1
          failures.current.set(normalised, { count, lastAt: now })
          // An email without an account is never locked, so stop counting instead of saying "0 left".
          const triesLeft = accountSettings.signInTries - count
          setProblem({ reason: 'invalid', triesLeft: triesLeft > 0 ? triesLeft : undefined })
        } else if (error.reason === 'locked') {
          // Only this account is locked: the form stays usable for another one.
          failures.current.delete(normalised)
          setProblem({ reason: 'locked' })
        } else if (error.reason === 'rate-limited') {
          syncClock()
          setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 60) * 1000)
          setProblem({ reason: 'rate-limited' })
        } else {
          setProblem({ reason: error.reason, email: kind === 'EMAIL' ? normalised : undefined, identifier: normalised })
        }
      }
    },
    mapError: (error) => toSubmitFailure(error),
  })

  // The "too many requests" message disappears by itself when the wait is over.
  const shownProblem = problem?.reason === 'rate-limited' && !waiting ? null : problem

  const { state: resend, resend: resendActivation } = useResendActivation(problem?.identifier)

  return { form, problem: shownProblem, waiting, waitSeconds, sessionExpired: endReason === 'expired', resend, resendActivation }
}
