import type { StatusTone } from '@/config/reference'

export const toneStyles: Record<StatusTone, string> = {
  neutral: 'bg-sunken text-ink-2',
  info: 'bg-sunken text-ink-2',
  success: 'bg-[#DCEDE6] text-[#1F5A4A]',
  warning: 'bg-[#FCF0D4] text-ink',
  danger: 'bg-[#FBE7E7] text-danger',
}

export const roomCardStyles = {
  badge: 'inline-flex items-center rounded-full px-2.5 py-[3px] text-xs font-semibold whitespace-nowrap',
  badgeLarge: 'inline-flex items-center rounded-full px-3.5 py-1.5 text-sm font-semibold whitespace-nowrap',

  row: {
    // Thumbnail | name, branch and amenities | photos | status. Stacks under `md`.
    root: 'relative grid grid-cols-[88px_minmax(0,1fr)] items-start gap-x-4 gap-y-3 px-4 py-4 sm:grid-cols-[112px_minmax(0,1fr)] sm:px-6 sm:py-[18px] md:grid-cols-[112px_minmax(0,1.6fr)_120px_150px] md:items-center md:gap-4',
    selected: 'bg-sunken',
    media: 'aspect-[4/3] w-full overflow-hidden rounded-xl bg-hover',
    image: 'block size-full object-cover',
    placeholder:
      'flex aspect-[4/3] w-full items-center justify-center rounded-xl border-[1.5px] border-dashed border-ink bg-sunken p-1 text-center text-xs font-semibold text-ink-2',
    body: 'flex min-w-0 flex-col gap-0.5',
    title: 'm-0 font-display text-lg font-bold tracking-[-0.02em]',
    // Stretched link: the whole row opens the room, actions stay clickable above it.
    link: 'no-underline after:absolute after:inset-0 after:content-[""] focus-visible:outline-none focus-visible:after:outline-2 focus-visible:after:-outline-offset-4 focus-visible:after:outline-sage-600',
    meta: 'text-meta text-ink-2',
    reason: 'mt-1 text-meta font-medium text-danger',
    // Under `md` these sit under the name, in the second column.
    cell: 'col-start-2 text-meta text-ink-2 md:col-start-auto',
    cellStack: 'col-start-2 flex flex-wrap items-center gap-2 md:col-start-auto',
    actions: 'relative z-10 flex gap-2',
  },

  summary: {
    root: 'flex flex-col gap-3',
    top: 'flex flex-wrap items-end justify-between gap-4',
    titleBlock: 'flex min-w-0 flex-col gap-2',
    title: 'm-0 font-display text-display font-extrabold tracking-display [overflow-wrap:anywhere]',
    meta: 'm-0 text-body text-ink-2',
    hint: 'm-0 text-meta text-ink-3',
    reason: 'm-0 rounded-[14px] bg-[#FBE7E7] px-4 py-3 text-sm text-ink',
    actions: 'flex flex-wrap gap-2',
  },
} as const
