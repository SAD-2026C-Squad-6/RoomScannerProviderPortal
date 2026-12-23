import type { ReactNode } from 'react'

export interface PageMessageProps {
  title: ReactNode
  /** h1 when the message replaces the whole page, h2 inside a page. */
  titleAs?: 'h1' | 'h2'
  /** Focus the title when shown: for a message that replaces what the host was using. */
  focusTitle?: boolean
  /** Small grey label above the title, e.g. "Account created". */
  eyebrow?: ReactNode
  /** success adds the sage tick beside the title. */
  tone?: 'neutral' | 'success'
  children?: ReactNode
  /** Links or buttons: "Back to Rooms", "Try again", "Sign in". */
  actions?: ReactNode
  className?: string
}
