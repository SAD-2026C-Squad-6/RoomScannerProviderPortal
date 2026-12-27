import { useState } from 'react'

import { useApiQuery } from '@/shared/hooks'
import { useSessionActions } from '@/state'

import { GoogleFailure, type GoogleFailureReason } from '../errors'
import { readReturnTo, rememberReturnTo } from '../returnTo'
import { googleAuthService } from '../services'

/** The Continue with Google link; remembers where to come back to (PP-REG-U01, LOGIN-U01). */
export function useGoogleSignInLink(intent: 'sign-in' | 'sign-up', returnTo?: unknown) {
  const [state] = useState(() => googleAuthService.createState())
  return {
    href: googleAuthService.signInUrl(intent, state),
    onClick: () => {
      googleAuthService.saveState(state)
      rememberReturnTo(returnTo)
    },
  }
}

export type GoogleCallbackState = 'working' | 'signed-in' | 'signup-required' | GoogleFailureReason | 'failed'

/**
 * Back from Google with ?code= (or ?error= when the host backed out): signs a returning host in,
 * or sends a new one to finish sign-up. A return that this tab didn't start is not used, so a
 * link from someone else can't sign the host in to another account.
 */
export function useGoogleCallback(code: string | null, providerError: string | null, returnedState: string | null) {
  const { startSession } = useSessionActions()
  const expected = googleAuthService.matchesSavedState(returnedState)
  const usable = Boolean(code) && !providerError && expected
  const query = useApiQuery(
    ['auth', 'google', code ?? ''],
    () =>
      googleAuthService.exchange(code!).then((result) => {
        if (result.kind === 'signed-in') startSession(result.session)
        return result
      }),
    { enabled: usable, subject: 'account' },
  )
  let state: GoogleCallbackState
  if (providerError) state = providerError === 'access_denied' ? 'cancelled' : 'failed'
  else if (!code || !expected) state = 'invalid'
  else if (query.status === 'loading') state = 'working'
  else if (query.status === 'success') state = query.data!.kind
  else state = query.error?.cause instanceof GoogleFailure ? query.error.cause.reason : 'failed'
  return {
    state,
    returnTo: readReturnTo(),
    error: state === 'failed' && !providerError ? query.error : null,
    retry: query.refetch,
    retrying: query.fetching,
  }
}
