import { actionButtonClasses } from './actionButtonClasses'

// Design styling for the headless components (src/headless), so screens pass one object
// instead of spelling out classes. Plain objects: lint keeps shared/ from importing headless,
// and TypeScript checks the shape where a screen passes them in.

/** ConfirmDialog in the design's red confirm panel. */
export const dangerConfirmClasses = {
  root: 'fixed inset-0 z-50 flex items-center justify-center p-4',
  backdrop: 'fixed inset-0 bg-ink/30',
  panel: 'relative flex w-full max-w-[480px] flex-col gap-3 rounded-panel border-[1.5px] border-ink bg-danger-bg p-5 text-sm shadow-card',
  title: 'font-display text-lg font-bold tracking-title',
  error: 'font-semibold text-danger',
  actions: 'flex flex-wrap gap-2 pt-1',
  confirm: actionButtonClasses.danger,
  cancel: actionButtonClasses.outline,
}

/** SearchableSelect as the design's pill picker ("Branch  Sunrise Da Lat  ⌄") with a card dropdown. */
export const pillSelectClasses = {
  root: 'relative flex h-10.5 items-center gap-2 rounded-full border-[1.5px] border-ink bg-surface pr-1 pl-4 text-sm focus-within:outline-2 focus-within:outline-offset-3 focus-within:outline-sage-600',
  label: 'font-medium',
  input: 'h-full w-44 bg-transparent font-semibold outline-none',
  button: 'flex h-9 w-9 cursor-pointer items-center justify-center rounded-full hover:bg-hover',
  options:
    'absolute top-[calc(100%+6px)] inset-x-0 z-20 max-h-[280px] min-w-[240px] overflow-y-auto rounded-panel border-[1.5px] border-ink bg-surface p-1.5 shadow-card',
  option: 'cursor-pointer rounded-field px-3 py-2 data-[focus]:bg-hover data-[selected]:bg-sage-50',
  empty: 'px-3 py-2 text-ink-3',
}

/** Select styled as a form field (matching fieldClasses) with a rounded card dropdown below the control. */
export const fieldSelectClasses = {
  root: 'flex flex-col gap-1.5 text-sm font-semibold',
  label: '',
  wrapper: 'relative',
  button:
    'flex h-11.5 w-full min-w-0 cursor-pointer items-center justify-between gap-2 rounded-field border-[1.5px] border-ink bg-surface px-3.5 text-left text-body font-normal text-ink focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-sage-600 disabled:cursor-not-allowed disabled:bg-sunken',
  value: 'truncate',
  options:
    'absolute top-[calc(100%+6px)] inset-x-0 z-20 max-h-[240px] overflow-y-auto rounded-panel border-[1.5px] border-ink bg-surface p-1.5 shadow-card focus:outline-none',
  option:
    'flex cursor-pointer items-center justify-between rounded-field px-3 py-2 text-body font-normal text-ink data-[focus]:bg-hover data-[selected]:bg-sage-50 data-[selected]:font-semibold',
}

/** Tabs as the design's segmented pills, with the active tab filled in ink. */
export const tabsClasses = {
  list: 'flex flex-wrap gap-2',
  tab: `${actionButtonClasses.toggle} data-[selected]:bg-ink data-[selected]:text-surface`,
  panels: 'pt-4',
}
