export const tabsStyles = {
  segmentedList: 'inline-flex max-w-full flex-wrap gap-0.5 rounded-full border-[1.5px] border-ink bg-surface p-1 text-sm font-medium',
  segmentedTab:
    'cursor-pointer rounded-full px-3.5 py-[7px] text-ink whitespace-nowrap hover:bg-hover focus:outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-offset-2 focus-visible:outline-sage-600 ' +
    'data-selected:bg-ink data-selected:text-white data-selected:hover:bg-ink data-disabled:cursor-not-allowed data-disabled:opacity-50',
  underlineList: 'flex max-w-full gap-5 overflow-x-auto border-b-[1.5px] border-ink text-sm font-semibold',
  underlineTab:
    '-mb-[1.5px] cursor-pointer border-b-[3px] border-transparent pb-2.5 text-ink-4 whitespace-nowrap hover:text-ink focus:outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-sage-600 ' +
    'data-selected:border-ink data-selected:text-ink data-disabled:cursor-not-allowed data-disabled:opacity-50',
  count: 'ml-1.5 tabular-nums',
  panel: 'rounded-sm focus:outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-offset-4 focus-visible:outline-sage-600',
}
