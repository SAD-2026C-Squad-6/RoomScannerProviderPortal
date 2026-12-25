import type { CardPadding, CardVariant } from './types'

export const cardStyles = {
  base: 'min-w-0 rounded-card',
  variants: {
    raised: 'border-[1.5px] border-ink bg-surface shadow-card',
    flat: 'border-[1.5px] border-ink bg-surface',
    dashed: 'border-[1.5px] border-dashed border-ink bg-surface',
    highlight: 'border-[1.5px] border-sage-600 bg-sage-50',
  } satisfies Record<CardVariant, string>,
  padding: {
    none: 'overflow-hidden',
    sm: 'p-4 sm:px-5',
    md: 'p-5 sm:px-[22px]',
    lg: 'p-5 sm:p-6 sm:pb-7',
  } satisfies Record<CardPadding, string>,
}
