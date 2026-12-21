import { useCallback, useState } from 'react'

import type { DialogState } from './types'

/**
 * Open/close state for a Dialog or Drawer, with an optional payload saying what it shows.
 * The payload is kept while closing so the content doesn't vanish during the exit transition.
 */
export function useDialog<T = undefined>(): DialogState<T> {
  const [state, setState] = useState<{ isOpen: boolean; payload: T | null }>({ isOpen: false, payload: null })

  const open = useCallback((payload?: T) => setState({ isOpen: true, payload: payload ?? null }), [])
  const close = useCallback(() => setState((current) => ({ ...current, isOpen: false })), [])

  return { isOpen: state.isOpen, payload: state.payload, open, close }
}
