import { useEffect, useId, useRef } from 'react'

import { Button } from '@/ui'
import { cx } from '@/utils/cx'

import { confirmStyles } from './Confirm.styles'
import type { InlineConfirmProps } from './types'

/**
 * The design's inline confirmation: a red box in place, the bold question, what will happen, a red
 * action and "Keep it". Renders nothing until state.ask() is called.
 */
export function InlineConfirm<T>({
  state,
  title,
  message,
  confirmLabel,
  cancelLabel = 'Keep it',
  pendingLabel,
  error,
  children,
  layout = 'row',
  className,
}: InlineConfirmProps<T>) {
  const titleId = useId()
  const boxRef = useRef<HTMLDivElement>(null)
  const visible = state.isAsking

  useEffect(() => {
    // Move focus into the question so keyboard and screen-reader users land on it.
    if (visible) boxRef.current?.focus()
  }, [visible])

  if (!visible) return null
  const size = layout === 'row' ? 'md' : 'lg'

  return (
    <div
      ref={boxRef}
      role="group"
      aria-labelledby={titleId}
      tabIndex={-1}
      className={cx(confirmStyles.box, layout === 'row' ? confirmStyles.row : confirmStyles.stack, className)}
      onKeyDown={(event) => {
        if (event.key === 'Escape') state.cancel()
      }}
    >
      <p className={confirmStyles.text}>
        <strong id={titleId} className={confirmStyles.title}>
          {title}
        </strong>{' '}
        {message}
      </p>
      {children}
      {error && (
        <p role="alert" className={confirmStyles.error}>
          {error}
        </p>
      )}
      <span className={confirmStyles.actions}>
        <Button variant="danger" size={size} loading={state.isPending} loadingText={pendingLabel} onClick={() => void state.confirm()}>
          {confirmLabel}
        </Button>
        <Button variant="secondary" size={size} disabled={state.isPending} onClick={state.cancel}>
          {cancelLabel}
        </Button>
      </span>
    </div>
  )
}
