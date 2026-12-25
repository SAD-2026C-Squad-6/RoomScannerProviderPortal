export const shellStyles = {
  page: 'min-h-svh bg-paper px-[clamp(16px,4vw,48px)] pt-5 pb-28 text-ink md:pb-14',
  inner: 'mx-auto flex w-full max-w-page flex-col gap-8',
  skip:
    'sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-full focus:bg-ink focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-white',
  header: 'flex flex-wrap items-center justify-between gap-4',
  homeLink: 'flex items-center gap-2.5 text-ink no-underline',
  // Desktop pill navigation (design header).
  nav: 'hidden flex-wrap gap-0.5 rounded-full border-[1.5px] border-ink bg-surface p-1 text-sm font-medium md:flex',
  navLink:
    'flex items-center gap-1.5 rounded-full px-4 py-2 text-ink no-underline hover:bg-hover hover:text-ink aria-[current=page]:bg-ink aria-[current=page]:text-white',
  badge: 'rounded-full bg-sage-300 px-[7px] text-xs font-semibold text-ink',
  account: 'flex items-center gap-2.5 text-sm font-medium text-ink no-underline hover:text-sage-600',
  accountName: 'hidden sm:inline',
  main: 'flex min-w-0 flex-col gap-8 focus:outline-none',
  // Phone bottom bar.
  bottom:
    'fixed inset-x-0 bottom-0 z-30 border-t-[1.5px] border-ink bg-surface px-2 pt-1.5 pb-[calc(6px+env(safe-area-inset-bottom))] md:hidden',
  bottomList: 'm-0 grid list-none grid-cols-5 p-0',
  bottomLink:
    'relative flex min-h-12 w-full cursor-pointer flex-col items-center justify-center gap-0.5 rounded-panel border-0 bg-transparent font-body text-[11px] font-medium text-ink-3 no-underline aria-[current=page]:text-ink aria-[current=page]:[&>svg]:text-sage-600 aria-expanded:text-ink',
  bottomBadge: 'absolute top-0.5 left-1/2 ml-2 rounded-full bg-sage-300 px-1.5 text-[10px] font-semibold text-ink',
  moreList: 'm-0 flex list-none flex-col gap-1 p-0',
  moreLink:
    'flex min-h-12 items-center gap-3 rounded-panel px-3 text-[15px] font-medium text-ink no-underline hover:bg-hover aria-[current=page]:bg-ink aria-[current=page]:text-white',
  offline: 'rounded-panel bg-warning-50 px-4 py-3 text-sm text-ink',
}
