import { cx } from '@/utils/cx'

import { cardStyles } from './Card.styles'
import type { CardProps } from './types'

/** The design's card surface: white, 22 px radius, 1.5 px ink outline. */
export function Card({ variant = 'raised', padding = 'md', as: Component = 'div', className, children, ...rest }: CardProps) {
  return (
    <Component className={cx(cardStyles.base, cardStyles.variants[variant], cardStyles.padding[padding], className)} {...rest}>
      {children}
    </Component>
  )
}
