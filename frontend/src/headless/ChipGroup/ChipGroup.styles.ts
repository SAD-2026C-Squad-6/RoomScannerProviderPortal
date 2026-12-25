export const chipGroupStyles = {
  root: 'flex flex-col gap-2.5',
  label: 'text-sm font-semibold text-ink',
  srOnly: 'sr-only',
  list: 'flex flex-wrap gap-2',
  chip: [
    'inline-flex h-11 items-center rounded-full border-[1.5px] border-ink px-3.5 text-meta font-medium transition-colors sm:h-[38px]',
    'disabled:cursor-not-allowed disabled:opacity-50',
  ].join(' '),
  chipOff: 'bg-surface text-ink enabled:hover:bg-hover',
  chipOn: 'bg-ink text-white',
  hint: 'text-meta text-ink-3',
} as const
