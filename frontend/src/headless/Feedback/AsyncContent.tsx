import { Skeleton } from '@/ui'

import { ErrorPage } from './ErrorPage'
import { feedbackStyles } from './Feedback.styles'
import type { AsyncContentProps } from './types'

/**
 * Page-level loading and error states around content that needs data first (room details,
 * profile). Lists use HeadlessList, which also keeps rows on a failed refresh.
 */
export function AsyncContent({ status, error, onRetry, loading, errorActions, children }: AsyncContentProps) {
  if (status === 'loading')
    return (
      <div aria-busy="true" aria-label="Loading">
        {loading ?? (
          <div className={feedbackStyles.loading}>
            <Skeleton className={feedbackStyles.loadingBlock} />
            <Skeleton className={feedbackStyles.loadingBlock} />
          </div>
        )}
      </div>
    )
  if (status === 'error' && error) return <ErrorPage error={error} onRetry={onRetry} actions={errorActions} titleAs="h2" />
  return <>{children}</>
}
