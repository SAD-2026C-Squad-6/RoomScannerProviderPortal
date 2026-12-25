export const chipStyles = {
  fieldset: 'm-0 min-w-0 border-0 p-0',
  legend: 'mb-2.5 p-0 text-sm font-semibold text-ink',
  row: 'flex flex-wrap gap-2',
  chip:
    'h-10 cursor-pointer rounded-full border-[1.5px] border-ink bg-surface px-4 font-body text-sm font-medium text-ink transition-colors ' +
    'hover:bg-hover aria-pressed:bg-ink aria-pressed:text-white data-checked:bg-ink data-checked:text-white ' +
    'disabled:cursor-not-allowed disabled:opacity-50 data-disabled:cursor-not-allowed data-disabled:opacity-50',
  hint: 'mt-2 mb-0 text-meta text-ink-4',
  error: 'mt-2 mb-0 text-meta font-medium text-danger',
}
