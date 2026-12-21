import { cx } from '@/utils/cx'

import { headingStyles, pageHeaderStyles } from './PageHeader.styles'
import type { HeadingProps, PageHeaderProps } from './types'

/** The top of every page: one h1 in the display face, with page actions on the right. */
export function PageHeader({ title, eyebrow, description, back, actions, size = 'display', className }: PageHeaderProps) {
  return (
    <header className={cx(pageHeaderStyles.root, className)}>
      {back}
      <div className={pageHeaderStyles.row}>
        <div className={pageHeaderStyles.titles}>
          {eyebrow && <p className={pageHeaderStyles.eyebrow}>{eyebrow}</p>}
          <h1 className={size === 'hero' ? pageHeaderStyles.hero : pageHeaderStyles.display}>{title}</h1>
          {description && <p className={pageHeaderStyles.description}>{description}</p>}
        </div>
        {actions && <div className={pageHeaderStyles.actions}>{actions}</div>}
      </div>
    </header>
  )
}

/** Section and card titles in the display face. */
export function Heading({ as: Component = 'h2', size = 'lg', id, className, children }: HeadingProps) {
  return (
    <Component id={id} className={cx(headingStyles[size], className)}>
      {children}
    </Component>
  )
}
