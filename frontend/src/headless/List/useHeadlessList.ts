import type { ListStatus, ListView } from './types'

/**
 * Which of the four list states to show. Items already on screen win over a failed reload, which
 * then shows as a notice above them instead of replacing them.
 */
export function useHeadlessList({ status, itemCount }: { status: ListStatus; itemCount: number }) {
  let view: ListView = 'items'
  if (itemCount === 0) view = status === 'loading' ? 'loading' : status === 'error' ? 'error' : 'empty'
  return { view, staleError: status === 'error' && itemCount > 0 }
}
