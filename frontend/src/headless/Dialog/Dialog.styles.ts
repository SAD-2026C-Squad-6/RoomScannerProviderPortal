export const dialogStyles = {
  root: 'relative z-50',
  backdrop: 'fixed inset-0 bg-ink/40 transition-opacity duration-200 data-closed:opacity-0 motion-reduce:transition-none',
  viewport: 'fixed inset-0 flex w-screen items-end justify-center overflow-y-auto sm:items-center sm:p-6',
  panel:
    'relative flex max-h-[92svh] w-full flex-col gap-5 overflow-y-auto border-[1.5px] border-ink bg-surface p-5 pt-6 shadow-card ' +
    'rounded-t-card sm:rounded-card sm:p-6 focus:outline-none transition duration-200 data-closed:translate-y-6 data-closed:opacity-0 motion-reduce:transition-none',
  sizes: { sm: 'sm:max-w-md', md: 'sm:max-w-xl', lg: 'sm:max-w-3xl' },
  drawerViewport: 'fixed inset-y-0 right-0 flex w-full max-w-full sm:max-w-xl',
  drawerPanel:
    'flex h-full w-full flex-col gap-5 overflow-y-auto border-ink bg-surface p-5 pt-6 sm:border-l-[1.5px] sm:p-6 ' +
    'focus:outline-none transition duration-200 data-closed:translate-x-8 data-closed:opacity-0 motion-reduce:transition-none',
  header: 'flex items-start justify-between gap-4',
  titles: 'flex min-w-0 flex-col gap-1.5',
  title: 'm-0 font-display text-2xl leading-tight font-bold tracking-title',
  description: 'm-0 text-body leading-normal text-ink-2',
  close:
    'inline-flex size-10 shrink-0 cursor-pointer items-center justify-center rounded-full border-[1.5px] border-ink bg-surface text-ink hover:bg-hover',
  body: 'flex flex-col gap-4',
  footer: 'flex flex-wrap items-center gap-2.5 border-t-2 border-dotted border-ink pt-4',
}
