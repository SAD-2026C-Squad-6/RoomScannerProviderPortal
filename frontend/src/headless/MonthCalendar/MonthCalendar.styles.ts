export const monthCalendarStyles = {
  root: 'flex flex-col gap-3',
  header: 'flex items-center justify-between gap-2',
  title: 'font-display text-[17px] font-bold',
  nav: [
    'inline-flex size-11 items-center justify-center rounded-full border-[1.5px] border-ink bg-surface text-ink sm:size-10',
    'enabled:hover:bg-hover disabled:cursor-not-allowed disabled:opacity-40',
  ].join(' '),
  icon: 'size-4',
  table: 'w-full table-fixed border-separate border-spacing-1',
  weekday: 'pb-1 text-center text-xs font-semibold text-ink-3',
  cell: 'p-0 align-top',
  outside: 'block min-h-12 sm:min-h-16',
  day: [
    'flex min-h-12 w-full flex-col items-center justify-start gap-0.5 rounded-[10px] border-[1.5px] px-0.5 py-1 text-sm tabular-nums sm:min-h-16 sm:items-start sm:px-2 sm:py-1.5',
    'disabled:cursor-not-allowed',
  ].join(' '),
  dayDefault: 'border-transparent bg-sunken text-ink enabled:hover:border-ink',
  dayToday: 'font-bold !border-ink/50 border-dashed',
  daySelected: '!border-ink shadow-[0_3px_0_var(--color-ink)]',
  dayNumber: 'leading-none',
} as const
