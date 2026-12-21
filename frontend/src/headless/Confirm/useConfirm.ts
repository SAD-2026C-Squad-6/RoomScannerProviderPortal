import { useCallback, useEffect, useRef, useState } from 'react'

import type { ConfirmState, UseConfirmOptions } from './types'

interface State<T> {
  status: 'idle' | 'asking' | 'pending'
  payload: T | null
  error: unknown
}

/**
 * Behaviour of every destructive confirmation (archive, decline, cancel a package): ask → confirm
 * or cancel, with a pending state and the error kept on failure so the user can retry or back out.
 * The look (inline box or modal) is chosen by the page.
 */
export function useConfirm<T = undefined>({ onConfirm }: UseConfirmOptions<T>): ConfirmState<T> {
  const [state, setState] = useState<State<T>>({ status: 'idle', payload: null, error: null })
  // Handlers read the latest state and callback through refs, so they keep a stable identity.
  const stateRef = useRef(state)
  const onConfirmRef = useRef(onConfirm)
  useEffect(() => {
    stateRef.current = state
    onConfirmRef.current = onConfirm
  })
  const returnFocus = useRef<HTMLElement | null>(null)

  const restoreFocus = () => {
    const target = returnFocus.current
    returnFocus.current = null
    if (target?.isConnected) target.focus()
  }

  const ask = useCallback((payload?: T) => {
    if (stateRef.current.status === 'pending') return
    returnFocus.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    setState({ status: 'asking', payload: payload ?? null, error: null })
  }, [])

  const cancel = useCallback(() => {
    if (stateRef.current.status !== 'asking') return
    setState((current) => ({ ...current, status: 'idle', error: null }))
    restoreFocus()
  }, [])

  const confirm = useCallback(async () => {
    const current = stateRef.current
    if (current.status !== 'asking') return
    const pending = { ...current, status: 'pending' as const, error: null }
    stateRef.current = pending
    setState(pending)
    try {
      await onConfirmRef.current(current.payload as T)
      setState({ status: 'idle', payload: current.payload, error: null })
      restoreFocus()
    } catch (error) {
      setState({ status: 'asking', payload: current.payload, error })
    }
  }, [])

  return {
    status: state.status,
    payload: state.payload,
    error: state.error,
    isAsking: state.status !== 'idle',
    isPending: state.status === 'pending',
    ask,
    cancel,
    confirm,
  }
}
