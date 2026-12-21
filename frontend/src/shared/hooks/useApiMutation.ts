import { useCallback, useEffect, useRef, useState } from 'react'

import { toUserError, type UserError, type UserErrorContext } from '@/shared/errors'

import { invalidateQueries, type QueryKey } from './queryRegistry'

export interface UseApiMutationOptions<R> extends UserErrorContext {
  /** Query key prefixes to refresh after success, e.g. [['bookings']]. */
  invalidates?: QueryKey[]
  onSuccess?: (result: R) => void
}

export type MutationOutcome<R> = { ok: true; data: R } | { ok: false; error: UserError }

export interface UseApiMutationResult<A extends unknown[], R> {
  /** Runs the change. Never throws: check `ok`. A second call while one is pending is ignored. */
  mutate: (...args: A) => Promise<MutationOutcome<R>>
  /** Same, but rejects with the original error (for useForm's onSubmit and useConfirm). */
  run: (...args: A) => Promise<R>
  pending: boolean
  error: UserError | null
  data: R | undefined
  reset: () => void
}

/** One write action (approve, archive, save) with its pending and error state. */
export function useApiMutation<A extends unknown[], R>(action: (...args: A) => Promise<R>, options: UseApiMutationOptions<R> = {}): UseApiMutationResult<A, R> {
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<UserError | null>(null)
  const [data, setData] = useState<R | undefined>(undefined)
  const latest = useRef({ action, options })
  useEffect(() => {
    latest.current = { action, options }
  })
  const inFlight = useRef<Promise<R> | null>(null)

  const run = useCallback((...args: A): Promise<R> => {
    if (inFlight.current) return inFlight.current
    const { action: current, options: settings } = latest.current
    setPending(true)
    setError(null)
    const promise = current(...args).then(
      (result) => {
        inFlight.current = null
        setPending(false)
        setData(result)
        if (settings.invalidates?.length) invalidateQueries(...settings.invalidates)
        settings.onSuccess?.(result)
        return result
      },
      (failure: unknown) => {
        inFlight.current = null
        setPending(false)
        setError(toUserError(failure, { subject: settings.subject }))
        throw failure
      },
    )
    inFlight.current = promise
    return promise
  }, [])

  const mutate = useCallback(
    (...args: A): Promise<MutationOutcome<R>> =>
      run(...args).then(
        (result) => ({ ok: true as const, data: result }),
        (failure: unknown) => ({ ok: false as const, error: toUserError(failure, { subject: latest.current.options.subject }) }),
      ),
    [run],
  )

  const reset = useCallback(() => {
    setError(null)
    setData(undefined)
  }, [])

  return { mutate, run, pending, error, data, reset }
}
