import { Spinner } from '../Spinner'
import { cx } from '@/utils/cx'

import { buttonStyles } from './Button.styles'
import type { ButtonProps } from './types'

/** The app's one button. Configure it with variant and size; style links with buttonStyles(). */
export function Button({
  variant,
  size,
  fullWidth,
  loading = false,
  loadingText,
  iconStart,
  iconEnd,
  className,
  disabled,
  type = 'button',
  children,
  onClick,
  ...rest
}: ButtonProps) {
  return (
    <button
      type={type}
      className={cx(buttonStyles({ variant, size, fullWidth }), className)}
      disabled={disabled}
      aria-busy={loading || undefined}
      aria-disabled={loading || undefined}
      onClick={loading ? (event) => event.preventDefault() : onClick}
      {...rest}
    >
      {loading ? <Spinner size={16} /> : iconStart}
      {loading && loadingText ? loadingText : children}
      {!loading && iconEnd}
    </button>
  )
}
