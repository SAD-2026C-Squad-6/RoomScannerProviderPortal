import type { ReactNode } from 'react'

/** What ErrorPage needs from a failure (shared/errors' UserError fits). */
export interface PageErrorInfo {
  kind?: string
  title: string
  message: string
  reference?: string
  retryable?: boolean
}

export interface ErrorPageProps {
  error: PageErrorInfo
  onRetry?: () => void
  retrying?: boolean
  /** Extra next steps, e.g. a "Back to Rooms" link. */
  actions?: ReactNode
  titleAs?: 'h1' | 'h2'
  className?: string
}

export interface AsyncContentProps {
  status: 'loading' | 'success' | 'error'
  error?: PageErrorInfo | null
  onRetry?: () => void
  /** Placeholder while the first load runs; skeleton blocks by default. */
  loading?: ReactNode
  /** Next steps on the error page. */
  errorActions?: ReactNode
  children: ReactNode
}

export interface ConflictNoticeProps {
  /** What was being edited, e.g. "room". */
  subject: string
  onReload: () => void
  reloading?: boolean
}
