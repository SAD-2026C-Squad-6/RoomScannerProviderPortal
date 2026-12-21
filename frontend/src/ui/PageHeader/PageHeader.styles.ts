import type { HeadingSize } from './types'

export const pageHeaderStyles = {
  root: 'flex flex-col gap-3',
  row: 'flex flex-wrap items-end justify-between gap-x-6 gap-y-4',
  titles: 'flex min-w-0 flex-col gap-3',
  eyebrow: 'm-0 text-body text-ink-4',
  display: 'm-0 font-display text-display font-extrabold tracking-display text-balance',
  hero: 'm-0 max-w-[11ch] font-display text-hero font-extrabold tracking-display',
  description: 'm-0 max-w-[60ch] text-body leading-normal text-ink-2',
  actions: 'flex flex-wrap items-center gap-2.5',
}

export const headingStyles: Record<HeadingSize, string> = {
  lg: 'm-0 font-display text-[28px] leading-tight font-bold tracking-title',
  md: 'm-0 font-display text-xl leading-tight font-bold tracking-title',
  sm: 'm-0 font-display text-[17px] leading-snug font-bold',
}
