import { useEffect, useRef } from 'react'

import { cx } from '@/utils/cx'

import { CheckIcon } from '../icons'
import { pageMessageStyles } from './PageMessage.styles'
import type { PageMessageProps } from './types'

/**
 * A whole-page message card (design "Errors" and "Success"): when the page can't show what was
 * asked for, or a task is finished, this takes its place and points to the next step.
 */
export function PageMessage({ title, titleAs: Title = 'h2', eyebrow, tone = 'neutral', children, actions, focusTitle = false, className }: PageMessageProps) {
  const heading = useRef<HTMLHeadingElement>(null)
  useEffect(() => {
    if (focusTitle) heading.current?.focus()
  }, [focusTitle])
  return (
    <section className={cx(pageMessageStyles.root, className)}>
      {eyebrow && <span className={pageMessageStyles.eyebrow}>{eyebrow}</span>}
      <div className={pageMessageStyles.heading}>
        {tone === 'success' && (
          <span aria-hidden="true" className={pageMessageStyles.tick}>
            <CheckIcon size={20} />
          </span>
        )}
        <Title ref={heading} tabIndex={focusTitle ? -1 : undefined} className={cx(pageMessageStyles.title, focusTitle && 'outline-none')}>
          {title}
        </Title>
      </div>
      {children && <div className={pageMessageStyles.body}>{children}</div>}
      {actions && <div className={pageMessageStyles.actions}>{actions}</div>}
    </section>
  )
}
