const smallPill =
  'inline-flex h-7 items-center rounded-full border-[1.5px] border-ink bg-surface px-2.5 text-xs font-semibold text-ink enabled:hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50'

export const imageUploaderStyles = {
  root: 'flex flex-col gap-3',
  header: 'flex flex-wrap items-baseline justify-between gap-x-4 gap-y-2',
  title: 'm-0 font-display text-2xl font-bold tracking-[-0.03em]',
  rules: 'text-sm text-ink-2',
  count: 'text-ink',
  // The cover takes a 2 × 2 block; the rest fill the grid around it.
  grid: 'grid grid-cols-2 auto-rows-[120px] gap-2.5 sm:grid-cols-3 sm:auto-rows-[150px] lg:grid-cols-4 lg:auto-rows-[170px]',
  tile: 'relative overflow-hidden rounded-2xl bg-hover',
  coverTile: 'col-span-2 row-span-2 rounded-card border-[1.5px] border-ink',
  tileBusy: 'opacity-60',
  image: 'block size-full object-cover',
  cover: 'absolute left-2.5 top-2.5 rounded-full bg-surface px-2.5 py-[3px] text-xs font-semibold text-ink',
  remove: `absolute right-2 top-2 ${smallPill}`,
  controls: 'absolute inset-x-2 bottom-2 flex flex-wrap gap-1.5',
  control: smallPill,
  addTile: [
    'relative flex flex-col items-center justify-center gap-1 rounded-2xl border-[1.5px] border-dashed border-ink p-3 text-center text-sm font-semibold transition-colors',
    'enabled:hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50',
  ].join(' '),
  addIdle: 'bg-sunken text-ink',
  addActive: 'bg-sage-300/30 text-ink',
  addHint: 'text-meta font-normal text-ink-3',
  pendingTile: 'flex flex-col items-center justify-center gap-2 rounded-2xl border-[1.5px] border-dashed border-line bg-sunken p-2 text-center text-meta text-ink-2',
  spinner: 'size-5 animate-spin rounded-full border-2 border-line border-t-ink',
  hiddenInput: 'sr-only',
  empty: 'rounded-2xl border-[1.5px] border-dashed border-line bg-sunken px-4 py-6 text-center text-sm text-ink-3',
  notice: 'rounded-[14px] bg-sunken px-4 py-3.5 text-sm text-ink-2',
  rejected: 'flex flex-col items-start gap-1.5',
  rejectedLine: 'text-meta font-medium text-danger',
  dismiss: smallPill,
} as const
