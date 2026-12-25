/**
 * Classes shared by the rooms components, defined once, in the Provider Portal design language
 * (ink outlines, pill buttons, paper background; tokens in src/index.css). Move into shared UI
 * primitives when that layer lands (context.md §7.2).
 */
const pill = 'inline-flex items-center justify-center gap-2 rounded-full font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-50'

export const button = {
  /** Main action: solid ink, turns sage on hover. */
  primary: `${pill} h-11 px-5 text-sm bg-ink text-white enabled:hover:bg-sage-600`,
  /** Second action: outlined. */
  secondary: `${pill} h-11 px-[18px] text-sm border-[1.5px] border-ink bg-surface text-ink enabled:hover:bg-hover`,
  /** Small outlined pill, e.g. on a photo. */
  small: `${pill} h-7 px-2.5 text-xs border-[1.5px] border-ink bg-surface text-ink enabled:hover:bg-hover`,
  /** Text-only action, e.g. "All rooms". */
  link: 'inline-flex min-h-11 items-center gap-1.5 self-start text-sm font-semibold text-ink hover:text-sage-600',
}

export const text = {
  pageTitle: 'm-0 font-display text-display font-extrabold tracking-display',
  sectionTitle: 'm-0 font-display text-2xl font-bold tracking-[-0.03em]',
  cardTitle: 'm-0 font-display text-[17px] font-bold',
  label: 'text-sm font-semibold text-ink-2',
  muted: 'text-meta text-ink-3',
  body: 'text-body text-ink-2',
}

export const surface = {
  /** Main cards: ink outline with the hard drop shadow. */
  card: 'card flex flex-col gap-5 p-5 sm:p-6',
  /** Side cards: outline only. */
  aside: 'flex flex-col gap-2 rounded-card border-[1.5px] border-ink bg-surface px-5 py-5 sm:px-[22px]',
  /** Separates a card's actions from its content. */
  actions: 'flex flex-wrap items-center gap-2.5 border-t-2 border-dotted border-ink pt-4',
}

export const notice = {
  /** Something failed; sits where the content would be. */
  error: 'flex flex-wrap items-center justify-between gap-3 rounded-[14px] bg-[#FBE7E7] px-4 py-3.5 text-sm text-ink',
  /** Needs attention but isn't a failure (stale version, read-only). */
  warning: 'flex flex-col gap-2.5 rounded-[14px] bg-[#FCF0D4] px-4 py-3.5 text-sm leading-normal text-ink',
  /** Calm information. */
  info: 'rounded-[14px] bg-sunken px-4 py-3.5 text-sm text-ink-2',
  /** A change went through. */
  success: 'text-sm font-semibold text-sage-600',
  /** One line in red, e.g. a refused file. */
  line: 'text-meta font-medium text-danger',
}

export const badge = {
  base: 'inline-flex items-center rounded-full px-2.5 py-[3px] text-xs font-semibold whitespace-nowrap',
  large: 'inline-flex items-center rounded-full px-3.5 py-1.5 text-sm font-semibold whitespace-nowrap',
}

export const skeleton = {
  block: 'animate-pulse rounded-xl bg-hover',
}
