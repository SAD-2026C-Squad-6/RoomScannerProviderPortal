/** The sign-in and sign-up card from the design (Sign in, Create account). */
export const authCardStyles = {
  card: 'flex flex-col gap-[18px] rounded-card border-[1.5px] border-ink bg-surface p-6 shadow-card sm:p-8',
  title: 'm-0 font-display text-[28px] font-bold tracking-title',
  /** Two fields side by side when there is room (country and phone). */
  pair: 'grid gap-[18px] sm:grid-cols-2 sm:items-start',
  footer: 'm-0 border-t-2 border-dotted border-ink pt-4 text-meta leading-normal text-ink-2',
  divider: 'flex items-center gap-3 text-meta text-ink-4 before:flex-1 before:border-t-2 before:border-dotted before:border-line after:flex-1 after:border-t-2 after:border-dotted after:border-line',
}
