import type { ReactNode } from 'react'

export interface StatusLineProps {
  /** success: sage text after a save. error: one red line, e.g. a refused photo. */
  tone?: 'success' | 'error' | 'neutral'
  children?: ReactNode
  /** A trailing action, e.g. an Undo button. */
  action?: ReactNode
  className?: string
}
