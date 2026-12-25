import { cx } from '@/utils/cx'

import type { FieldSize } from './types'

const control =
  'w-full min-w-0 border-[1.5px] border-ink bg-surface font-body text-[15px] font-normal text-ink ' +
  'placeholder:text-ink-4 disabled:cursor-not-allowed disabled:bg-sunken disabled:text-ink-4 aria-invalid:border-danger'

const controlSizes: Record<FieldSize, string> = {
  md: 'h-[46px] rounded-field px-3.5',
  lg: 'h-12 rounded-panel px-4',
}

export const fieldStyles = {
  root: 'flex min-w-0 flex-col gap-1.5',
  label: 'text-sm font-semibold text-ink',
  optional: 'font-normal text-ink-4',
  hint: 'm-0 text-meta font-normal text-ink-4',
  error: 'm-0 text-meta font-medium text-danger',
  adornmentWrap: 'relative flex',
  adornment: 'absolute top-1/2 right-2 -translate-y-1/2',
  withAdornment: 'pr-[76px]',
  textarea: cx(control, 'min-h-24 resize-y rounded-field px-3.5 py-2.5 leading-normal'),
  checkboxRow: 'inline-flex cursor-pointer items-center gap-2.5 text-sm',
  checkbox: 'm-0 size-[18px] shrink-0 cursor-pointer accent-ink',
}

export function controlStyles(size: FieldSize = 'md'): string {
  return cx(control, controlSizes[size])
}

export function selectStyles(size: FieldSize = 'md'): string {
  return cx(control, controlSizes[size], 'cursor-pointer pr-3')
}
