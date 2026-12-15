import type { ButtonHTMLAttributes } from 'react'

import { actionButtonClasses, type ActionButtonVariant } from './actionButtonClasses'

export interface ActionButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ActionButtonVariant
}

/** The design's pill button. Extra `className` handles placement only (e.g. `justify-self-start`). */
export function ActionButton({ variant = 'outline', className, type = 'button', ...props }: ActionButtonProps) {
  const classes = className ? `${actionButtonClasses[variant]} ${className}` : actionButtonClasses[variant]
  return <button type={type} className={classes} {...props} />
}
