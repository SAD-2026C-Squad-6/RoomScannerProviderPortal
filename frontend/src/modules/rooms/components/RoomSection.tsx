import { useId, type ReactNode } from 'react'

import { cx } from '@/utils/cx'

import { button, notice, surface, text } from './rooms.styles'

interface RoomSectionProps {
  title: string
  description?: ReactNode
  /** Shown on the right of the title, e.g. a count. */
  aside?: ReactNode
  /** `card`: outlined card with shadow. `plain`: straight on the page. */
  variant?: 'card' | 'plain'
  children: ReactNode
}

/** A titled part of the open room (Photos, Amenities, Availability). */
export function RoomSection({ title, description, aside, variant = 'card', children }: RoomSectionProps) {
  const titleId = useId()
  return (
    <section className={cx(variant === 'card' ? surface.card : 'flex flex-col gap-3')} aria-labelledby={titleId}>
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-2">
        <div className="flex flex-col gap-1">
          <h2 id={titleId} className={text.sectionTitle}>
            {title}
          </h2>
          {description && <p className={cx('m-0', text.body)}>{description}</p>}
        </div>
        {aside}
      </div>
      {children}
    </section>
  )
}

interface ErrorNoticeProps {
  message: string
  onRetry?: () => void
  retryLabel?: string
}

/** A failure with a way out (Nielsen #9). */
export function ErrorNotice({ message, onRetry, retryLabel = 'Try again' }: ErrorNoticeProps) {
  return (
    <div role="alert" className={notice.error}>
      <span>{message}</span>
      {onRetry && (
        <button type="button" onClick={onRetry} className={button.secondary}>
          {retryLabel}
        </button>
      )}
    </div>
  )
}

interface StaleNoticeProps {
  onReload: () => void
}

/** 409 VERSION_CONFLICT: someone else saved first (design: Errors › Saving a form). */
export function StaleNotice({ onReload }: StaleNoticeProps) {
  return (
    <div role="alert" className={notice.warning}>
      <span>
        <strong>Someone saved this room while you were editing.</strong> Your changes aren’t saved. Load the latest version, then make
        your change again.
      </span>
      <div>
        <button type="button" className={button.primary} onClick={onReload}>
          Load latest version
        </button>
      </div>
    </div>
  )
}
