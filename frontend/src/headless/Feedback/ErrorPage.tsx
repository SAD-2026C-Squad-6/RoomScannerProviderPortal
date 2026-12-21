import { Button, PageMessage } from '@/ui'

import { CopyButton } from './CopyButton'
import { feedbackStyles } from './Feedback.styles'
import type { ErrorPageProps } from './types'

/** The page's content could not be shown: say why in plain words and offer the next step. */
export function ErrorPage({ error, onRetry, retrying, actions, titleAs = 'h1', className }: ErrorPageProps) {
  const canRetry = Boolean(onRetry && error.retryable !== false)
  return (
    <div className={feedbackStyles.page}>
      <PageMessage
        title={error.title}
        titleAs={titleAs}
        className={className}
        actions={
          (canRetry || actions || error.reference) && (
            <>
              {canRetry && (
                <Button size="lg" onClick={onRetry} loading={retrying} loadingText="Trying again…">
                  Try again
                </Button>
              )}
              {actions}
              {error.reference && <CopyButton text={error.reference} />}
            </>
          )
        }
      >
        <p className={feedbackStyles.reference}>
          {error.message}
          {error.reference && (
            <>
              {' If it keeps happening, give support this reference: '}
              <strong>{error.reference}</strong>
            </>
          )}
        </p>
      </PageMessage>
    </div>
  )
}
