export const searchableSelectStyles = {
  wrap: 'relative',
  inputPad: 'pr-11',
  toggle: 'absolute inset-y-0 right-0 flex w-11 cursor-pointer items-center justify-center text-ink',
  options:
    'absolute top-[calc(100%+6px)] right-0 left-0 z-20 flex max-h-72 flex-col gap-0.5 overflow-y-auto rounded-panel border-[1.5px] border-ink bg-surface p-1 shadow-card empty:invisible focus:outline-none',
  option:
    'flex cursor-pointer items-center justify-between gap-3 rounded-chip px-3 py-[9px] text-sm text-ink ' +
    'data-focus:bg-hover data-selected:bg-ink data-selected:text-white data-disabled:cursor-not-allowed data-disabled:opacity-50',
  description: 'shrink-0 opacity-75',
  empty: 'px-3 py-[9px] text-sm text-ink-4',
}
