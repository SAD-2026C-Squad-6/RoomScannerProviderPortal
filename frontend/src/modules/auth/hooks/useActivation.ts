import { useApiQuery } from '@/shared/hooks'

import { ActivationFailure, type ActivationFailureReason } from '../errors'
import { authService } from '../services'

export type ActivationState = 'activating' | 'activated' | ActivationFailureReason | 'failed'

/** Confirms the email from an activation link as soon as the page opens (PP-REG-S03). */
export function useActivation(token: string | null) {
  const query = useApiQuery(['auth', 'activate', token ?? ''], () => authService.activate(token!).then(() => true), { enabled: Boolean(token), subject: 'account' })
  let state: ActivationState
  if (!token) state = 'invalid'
  else if (query.status === 'success') state = 'activated'
  else if (query.status === 'loading') state = 'activating'
  else state = query.error?.cause instanceof ActivationFailure ? query.error.cause.reason : 'failed'
  return { state, error: state === 'failed' ? query.error : null, retry: query.refetch, retrying: query.fetching }
}
