export const passwordStyles = {
  toggle:
    'h-8 cursor-pointer rounded-full border-0 bg-sunken px-3 font-body text-meta font-semibold text-ink hover:bg-hover',
  rules: 'm-0 grid list-none grid-cols-1 gap-x-3 gap-y-1 p-0 text-meta sm:grid-cols-2',
  // Each state is a whole set of classes: joining "met" onto "to do" left the CSS order to decide.
  ruleTodo: 'flex items-center gap-2 text-ink-3',
  ruleMet: 'flex items-center gap-2 font-semibold text-sage-800',
  dotTodo: 'size-3.5 shrink-0 rounded-full bg-surface shadow-[inset_0_0_0_1.5px_var(--color-line)]',
  dotMet: 'size-3.5 shrink-0 rounded-full bg-sage-300 shadow-[inset_0_0_0_1.5px_var(--color-sage-600)]',
}
