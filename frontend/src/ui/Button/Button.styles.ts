import { cx } from '@/utils/cx'

import type { ButtonSize, ButtonStyleOptions, ButtonVariant } from './types'

const base =
  'inline-flex items-center justify-center gap-2 rounded-full font-semibold whitespace-nowrap no-underline transition-colors ' +
  'cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 aria-disabled:cursor-not-allowed aria-disabled:opacity-50'

const variants: Record<ButtonVariant, string> = {
  primary: 'bg-ink text-white hover:bg-sage-600 hover:text-white enabled:active:bg-sage-800',
  secondary: 'border-[1.5px] border-ink bg-surface text-ink hover:bg-hover hover:text-ink',
  danger: 'bg-danger text-white hover:bg-[#8a2226] hover:text-white',
  subtle: 'bg-sunken text-ink hover:bg-hover hover:text-ink',
  link: 'h-auto min-h-0 rounded-none px-0 underline underline-offset-2 text-ink hover:text-sage-600',
}

const sizes: Record<ButtonSize, string> = {
  xs: 'h-7 px-2.5 text-xs',
  sm: 'h-[34px] px-3 text-xs',
  md: 'h-10 px-4 text-[13px]',
  lg: 'h-11 px-[18px] text-sm',
  xl: 'h-[50px] px-[22px] text-[15px]',
}

/** Link sizes only set the type size: a text link has no pill height. */
const linkSizes: Record<ButtonSize, string> = {
  xs: 'text-xs',
  sm: 'text-[13px]',
  md: 'text-sm',
  lg: 'text-sm',
  xl: 'text-[15px]',
}

/**
 * Button classes for any element: <button>, a router <Link> or an <a>. Pages use it to style links
 * as buttons, so there is one definition of every button in the app (FE-M01).
 */
export function buttonStyles({ variant = 'primary', size = 'lg', fullWidth = false }: ButtonStyleOptions = {}): string {
  return cx(base, variants[variant], variant === 'link' ? linkSizes[size] : sizes[size], fullWidth && 'w-full')
}
