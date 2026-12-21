import { cx } from '@/utils/cx'

import { skeletonStyles } from './Skeleton.styles'
import type { SkeletonProps } from './types'

/** Grey placeholder shapes shown on a first load, so the layout doesn't jump. */
export function Skeleton({ className, lines }: SkeletonProps) {
  if (!lines) return <span aria-hidden="true" className={cx('block', skeletonStyles.block, className)} />
  return (
    <span aria-hidden="true" className={cx(skeletonStyles.stack, className)}>
      {Array.from({ length: lines }, (_, index) => (
        <span key={index} className={cx('block', skeletonStyles.block, skeletonStyles.line, index === lines - 1 && lines > 1 && skeletonStyles.lastLine)} />
      ))}
    </span>
  )
}
