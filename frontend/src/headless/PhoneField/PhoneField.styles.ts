export const phoneStyles = {
  row: 'flex items-start gap-2',
  code: 'relative w-[7.5rem] shrink-0',
  codeInput: 'pr-9 font-semibold',
  toggle: 'absolute inset-y-0 right-0 flex w-9 cursor-pointer items-center justify-center text-ink',
  options:
    'absolute top-[calc(100%+6px)] left-0 z-20 flex max-h-72 w-72 max-w-[calc(100vw-2.5rem)] flex-col gap-0.5 overflow-y-auto rounded-panel border-[1.5px] border-ink bg-surface p-1 shadow-card empty:invisible focus:outline-none',
  option:
    'flex cursor-pointer items-center justify-between gap-3 rounded-chip px-3 py-[9px] text-sm text-ink data-focus:bg-hover data-selected:bg-ink data-selected:text-white',
  dial: 'shrink-0 font-semibold',
  empty: 'px-3 py-[9px] text-sm text-ink-4',
}
