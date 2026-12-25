import { cx } from '@/utils/cx'

import { noticeStyles } from './Notice.styles'
import type { NoticeProps } from './types'

/** A message box that sits where the content or the form would be. */
export function Notice({ tone = 'info', title, children, actions, role, className }: NoticeProps) {
  const liveRole = role ?? (tone === 'error' || tone === 'warning' ? 'alert' : 'status')
  return (
    <div role={liveRole} className={cx(noticeStyles.base, noticeStyles.tones[tone], className)}>
      {title && <p className={noticeStyles.title}>{title}</p>}
      {children && <div className={tone === 'error' ? noticeStyles.bodyError : noticeStyles.body}>{children}</div>}
      {actions && <div className={noticeStyles.actions}>{actions}</div>}
    </div>
  )
}
