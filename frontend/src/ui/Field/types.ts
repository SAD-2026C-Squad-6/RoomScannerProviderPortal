import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'

/** md: app forms (46 px, 12 px radius). lg: sign-in and sign-up forms (48 px, 14 px radius). */
export type FieldSize = 'md' | 'lg'

/** What FormField hands to its control so label, hint and error are announced together. */
export interface FieldControlProps {
  id: string
  'aria-invalid': boolean | undefined
  'aria-describedby': string | undefined
}

interface FieldChrome {
  label: ReactNode
  /** Help text under the control, e.g. "Moving a room keeps its bookings." */
  hint?: ReactNode
  /** Validation or server message; marks the control invalid. */
  error?: ReactNode
  /** Adds "(optional)" to the label, as the design does for optional fields. */
  optional?: boolean
  /** Classes for the wrapper (grid placement, width). */
  className?: string
}

export interface FormFieldProps extends FieldChrome {
  /** Fixed id for the control; one is generated when left out. */
  id?: string
  children: (control: FieldControlProps) => ReactNode
}

export interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'size'>, FieldChrome {
  size?: FieldSize
  /** Element inside the field's right edge, e.g. a Show/Hide password button. */
  endAdornment?: ReactNode
}

export interface TextInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'size'> {
  size?: FieldSize
  invalid?: boolean
}

export interface SelectFieldProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, 'size'>, FieldChrome {
  size?: FieldSize
  children: ReactNode
}

export interface TextAreaFieldProps extends TextareaHTMLAttributes<HTMLTextAreaElement>, FieldChrome {}

export interface CheckboxProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  label: ReactNode
}
