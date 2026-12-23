export const uploaderStyles = {
  root: 'flex flex-col gap-3',
  meta: 'm-0 text-sm text-ink-2',
  metaCount: 'text-ink',
  grid: 'grid grid-cols-2 gap-2.5 [grid-auto-rows:140px] sm:grid-cols-3 sm:[grid-auto-rows:170px] lg:grid-cols-4',
  tile: 'relative overflow-hidden rounded-tile bg-hover',
  cover: 'col-span-2 row-span-2 rounded-card border-[1.5px] border-ink',
  uploading: 'opacity-60',
  image: 'block size-full object-cover',
  badge: 'absolute top-2.5 left-2.5 rounded-full bg-surface px-2.5 py-[3px] text-xs font-semibold text-ink',
  spinner: 'absolute inset-0 flex items-center justify-center',
  tileButton:
    'h-7 cursor-pointer rounded-full border-[1.5px] border-ink bg-surface px-2.5 font-body text-xs font-semibold text-ink hover:bg-hover ' +
    'disabled:cursor-not-allowed disabled:opacity-60 aria-disabled:cursor-not-allowed aria-disabled:opacity-60',
  remove: 'absolute top-2 right-2',
  actions: 'absolute right-2 bottom-2 left-2 hidden flex-wrap gap-1.5 sm:flex',
  menu: 'absolute bottom-2 left-2 sm:hidden',
  menuItems:
    'z-30 flex w-44 flex-col gap-0.5 rounded-panel border-[1.5px] border-ink bg-surface p-1 shadow-card [--anchor-gap:6px] focus:outline-none',
  menuItem: 'w-full cursor-pointer rounded-chip px-3 py-2 text-left text-sm text-ink data-focus:bg-hover',
  add:
    'relative flex cursor-pointer flex-col items-center justify-center gap-1 rounded-tile border-[1.5px] border-dashed border-ink bg-sunken text-center text-sm font-semibold ' +
    'focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-ink has-disabled:cursor-not-allowed has-disabled:opacity-60',
  addHint: 'text-meta font-normal text-ink-3',
  file: 'absolute inset-0 size-full cursor-pointer opacity-0 disabled:cursor-not-allowed',
  note: 'm-0 text-sm font-semibold text-sage-800 empty:hidden',
  errors: 'm-0 flex list-none flex-col gap-1 p-0',
  error: 'text-meta font-medium text-danger',
}
