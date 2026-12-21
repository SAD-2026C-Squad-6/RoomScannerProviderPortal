import type { BadgeTone } from './types'

export const badgeStyles = {
  base: 'inline-flex items-center gap-1 rounded-full font-semibold whitespace-nowrap',
  sm: 'px-2.5 py-[3px] text-xs',
  lg: 'px-3.5 py-1.5 text-sm',
  tones: {
    neutral: 'bg-sunken text-ink-2',
    outline: 'bg-surface text-ink shadow-[inset_0_0_0_1.5px_var(--color-ink)]',
    success: 'bg-sage-50 text-sage-800',
    warning: 'bg-warning-50 text-ink',
    danger: 'bg-danger-50 text-danger',
    ink: 'bg-ink text-white',
  } satisfies Record<BadgeTone, string>,
  count: 'inline-flex min-w-5 items-center justify-center rounded-full bg-sage-300 px-[7px] text-xs font-semibold text-ink',
}
