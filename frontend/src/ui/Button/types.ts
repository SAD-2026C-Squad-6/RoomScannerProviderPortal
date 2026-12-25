import type { ComponentProps, ReactNode } from 'react'

/**
 * - primary: solid ink, the one main action of a view ("Save room", "Approve").
 * - secondary: ink outline on white ("Add branch", "Keep it").
 * - danger: solid red, confirms a destructive action ("Yes, archive it", "Decline request").
 * - subtle: grey fill, small in-field actions ("Show" password).
 * - link: underlined text ("Forgot password?", "Back to sign in").
 */
export type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'subtle' | 'link'

/** Pill heights from the design: xs 28, sm 34, md 40, lg 44, xl 50 px. */
export type ButtonSize = 'xs' | 'sm' | 'md' | 'lg' | 'xl'

export interface ButtonStyleOptions {
  variant?: ButtonVariant
  size?: ButtonSize
  /** Stretch to the container width (auth forms, mobile action bars). */
  fullWidth?: boolean
}

/** Includes `ref` (React 19 passes it as a prop), so dialogs can focus a button first. */
export interface ButtonProps extends ComponentProps<'button'>, ButtonStyleOptions {
  /** Shows a spinner, sets aria-busy and blocks clicks. */
  loading?: boolean
  /** Replaces the label while loading, e.g. "Saving…". */
  loadingText?: ReactNode
  iconStart?: ReactNode
  iconEnd?: ReactNode
}
