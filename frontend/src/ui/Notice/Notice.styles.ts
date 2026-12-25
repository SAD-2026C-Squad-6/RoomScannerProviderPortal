import type { NoticeTone } from './types'

export const noticeStyles = {
  base: 'flex flex-col gap-2 rounded-panel px-4 py-3.5 text-sm leading-normal',
  tones: {
    error: 'bg-danger-50 text-danger',
    warning: 'bg-warning-50 text-ink',
    info: 'bg-sunken text-ink',
    success: 'bg-sage-50 text-sage-800',
  } satisfies Record<NoticeTone, string>,
  title: 'm-0 font-semibold',
  body: 'm-0 text-ink',
  bodyError: 'm-0',
  actions: 'flex flex-wrap items-center gap-2.5 pt-0.5',
}
