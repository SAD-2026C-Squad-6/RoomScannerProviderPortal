import type { ReactNode } from 'react'

/**
 * - error: something failed (red).
 * - warning: needs attention but isn't a failure (amber): stale version, locked sign-in.
 * - info: calm, neutral information (grey): service temporarily unavailable.
 * - success: a step finished (sage): "Check your email".
 */
export type NoticeTone = 'error' | 'warning' | 'info' | 'success'

export interface NoticeProps {
  tone?: NoticeTone
  title?: ReactNode
  children?: ReactNode
  /** Buttons or links under the message ("Try again", "Load latest version"). */
  actions?: ReactNode
  /**
   * alert interrupts screen readers; status waits. Defaults: alert for error and warning,
   * status for info and success.
   */
  role?: 'alert' | 'status'
  className?: string
}
