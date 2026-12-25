import { cx } from '@/utils/cx'

import { avatarStyles } from './Avatar.styles'
import { initialsOf } from './initials'
import type { AvatarProps } from './types'

/** The provider's logo, or its initials in sage on ink. Decorative: the name is shown beside it. */
export function Avatar({ name, imageUrl, size = 36, className }: AvatarProps) {
  return (
    <span
      aria-hidden="true"
      className={cx(avatarStyles.root, className)}
      style={{ width: size, height: size, fontSize: Math.round(size * 0.36) }}
    >
      {imageUrl ? <img src={imageUrl} alt="" className={avatarStyles.image} /> : initialsOf(name)}
    </span>
  )
}
