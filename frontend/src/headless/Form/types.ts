import type { ChangeEvent, FormEvent, ReactNode } from 'react'

/** Any object of field values; declare it as an interface or type with one key per field. */
export type FormValues = object

/** A check for one field: a message when the value is wrong, otherwise null. */
export type FieldValidator<V extends FormValues, K extends keyof V> = (value: V[K], values: V) => string | null | undefined

export type FormValidators<V extends FormValues> = { [K in keyof V]?: FieldValidator<V, K> }

export type FormErrors<V extends FormValues> = Partial<Record<keyof V, string>>

/** How a failed submit is shown: messages under fields, and a message for the form as a whole. */
export interface SubmitFailure {
  fields?: Record<string, string>
  message?: ReactNode
}

export interface UseFormOptions<V extends FormValues> {
  initialValues: V
  validators?: FormValidators<V>
  /** Runs with valid values. Throw (or reject) to report a failure through mapError. */
  onSubmit: (values: V) => void | Promise<void>
  /** Turns a thrown error into field and form messages; the page knows the API's error shape. */
  mapError?: (error: unknown) => SubmitFailure
  /** Prefix for field ids, so error summaries and focus can find each control. */
  idPrefix?: string
}

/** Props for a text-like input bound to one field. */
export interface InputBinding {
  id: string
  name: string
  value: string
  onChange: (event: ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) => void
  onBlur: () => void
}

export interface UseFormResult<V extends FormValues> {
  values: V
  /** Errors to show now: after a field was left or a submit was tried, plus server errors. */
  errors: FormErrors<V>
  errorCount: number
  /** For the form-level message (failure not tied to a field). */
  formError: ReactNode
  submitting: boolean
  submitted: boolean
  dirty: boolean
  setValue: <K extends keyof V>(name: K, value: V[K]) => void
  setValues: (patch: Partial<V>) => void
  /** Marks a field as visited, so its error shows. */
  touch: (name: keyof V) => void
  input: (name: keyof V & string) => InputBinding
  idOf: (name: keyof V & string) => string
  handleSubmit: (event?: FormEvent) => Promise<void>
  /** Show server-side messages, e.g. after an asynchronous check outside submit. */
  setFailure: (failure: SubmitFailure) => void
  reset: (values?: V) => void
}
