export const selectStyles = {
  root: 'relative inline-flex min-w-0 flex-col gap-1.5',
  fieldLabel: 'text-sm font-semibold text-ink',
  pillButton:
    'inline-flex h-[42px] max-w-full cursor-pointer items-center gap-2 rounded-full border-[1.5px] border-ink bg-surface pr-3.5 pl-4 text-sm text-ink ' +
    'hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50',
  pillLabel: 'font-medium',
  pillValue: 'min-w-0 truncate font-semibold',
  fieldButton:
    'inline-flex h-[46px] w-full cursor-pointer items-center justify-between gap-2 rounded-field border-[1.5px] border-ink bg-surface px-3.5 text-left text-[15px] text-ink ' +
    'disabled:cursor-not-allowed disabled:bg-sunken',
  placeholder: 'text-ink-4',
  chevron: 'shrink-0 transition-transform data-open:rotate-180',
  options:
    'absolute top-[calc(100%+6px)] z-20 flex max-h-72 min-w-60 flex-col gap-0.5 overflow-y-auto rounded-panel border-[1.5px] border-ink bg-surface p-1 shadow-card focus:outline-none',
  alignLeft: 'left-0',
  alignRight: 'right-0',
  option:
    'flex cursor-pointer items-center justify-between gap-3 rounded-chip px-3 py-[9px] text-left text-sm text-ink ' +
    'data-focus:bg-hover data-selected:bg-ink data-selected:text-white data-disabled:cursor-not-allowed data-disabled:opacity-50',
  description: 'shrink-0 opacity-75',
}
