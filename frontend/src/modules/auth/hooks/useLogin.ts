import { useCallback, useEffect, useRef, useState } from 'react'

import { dialCodes } from '@/config/countries'
import { useForm } from '@/headless'
import { useSessionActions, useSessionState } from '@/state'
import { identifierKind, splitInternationalPhone } from '@/utils/validation'

import { LoginFailure, type LoginFailureReason } from '../errors'
import { authService } from '../services'

/** The server locks sign-in after 5 failures within 60 s (PP-LOGIN-M02); this mirrors it for the hint. */
const MAX_TRIES = 5

interface LoginValues {
  identifier: string
  password: string
}

export interface LoginProblem {
  reason: LoginFailureReason
  /** For "invalid": tries left before sign-in pauses (counted here; the server decides). */
  triesLeft?: number
  /** For "inactive": the email the link went to. */
  email?: string
}

function validateIdentifier(value: string): string | null {
  const trimmed = value.trim()
  if (!trimmed) return 'Enter your email or phone.'
  if (identifierKind(trimmed) === 'PHONE')
    return splitInternationalPhone(trimmed, dialCodes) ? null : 'Start a phone number with its country code, like +84 912 345 678.'
  return trimmed.includes('@') ? null : 'Enter an email like name@business.com.'
}

/** Seconds left on a lock, counting down once a second. Call sync() when the lock is set. */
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
 * (wrong details, locked with a countdown, email not confirmed, Google account, service down).
 */
export function useLogin() {
  const { startSession } = useSessionActions()
  const { endReason } = useSessionState()
  const [problem, setProblem] = useState<LoginProblem | null>(null)
  const [lockedUntil, setLockedUntil] = useState<number | null>(null)
  const failures = useRef(new Map<string, number>())
  const { seconds: lockSeconds, sync: syncClock } = useCountdown(lockedUntil)
  const locked = lockSeconds > 0

  const form = useForm<LoginValues>({
    initialValues: { identifier: '', password: '' },
    validators: {
      identifier: validateIdentifier,
      password: (value) => (value ? null : 'Enter your password.'),
    },
    onSubmit: async ({ identifier, password }) => {
      if (locked) return
      if (lockedUntil !== null) {
        // The pause is over: start counting tries again.
        failures.current.clear()
        setLockedUntil(null)
      }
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
          const count = (failures.current.get(normalised) ?? 0) + 1
          failures.current.set(normalised, count)
          setProblem({ reason: 'invalid', triesLeft: Math.max(0, MAX_TRIES - count) })
        } else if (error.reason === 'locked' || error.reason === 'rate-limited') {
          syncClock()
          setLockedUntil(Date.now() + (error.retryAfterSeconds ?? 60) * 1000)
          setProblem({ reason: error.reason })
        } else {
          setProblem({ reason: error.reason, email: kind === 'EMAIL' ? normalised : undefined })
        }
      }
    },
  })

  // A lock message disappears by itself when the pause is over.
  const lockProblem = problem?.reason === 'locked' || problem?.reason === 'rate-limited'
  const shownProblem = lockProblem && !locked ? null : problem

  const [resend, setResend] = useState<'idle' | 'sending' | 'sent' | 'failed'>('idle')
  const inactiveEmail = problem?.email
  const resendActivation = useCallback(async () => {
    if (!inactiveEmail) return
    setResend('sending')
    try {
      await authService.resendActivation(inactiveEmail)
      setResend('sent')
    } catch {
      setResend('failed')
    }
  }, [inactiveEmail])

  return { form, problem: shownProblem, locked, lockSeconds, sessionExpired: endReason === 'expired', resend, resendActivation }
}
