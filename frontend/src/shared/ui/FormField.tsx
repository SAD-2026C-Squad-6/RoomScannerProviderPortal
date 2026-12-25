import { useId, type ReactNode } from 'react'

/** Design input, select and textarea look: 46px tall, ink outline, field radius. */
export const fieldClasses =
  'h-11.5 min-w-0 rounded-field border-[1.5px] border-ink bg-surface px-3.5 text-body font-normal text-ink aria-invalid:border-danger disabled:bg-sunken'

/** Props to spread on the control, so its label, help and error are read with it. */
export interface FieldControlProps {
  id: string
  'aria-invalid': boolean
  'aria-describedby': string | undefined
}

export interface FormFieldProps {
  label: ReactNode
  /** Error copy for this field; shown in red and read with the control. */
  error?: string
  /** Help under the control, shown when there is no error. */
  hint?: ReactNode
  /** Renders the control; spread `control` on the input, select or textarea. */
  children: (control: FieldControlProps) => ReactNode
}

/** Label, control and its help or error, as in the design's forms. */
export function FormField({ label, error, hint, children }: FormFieldProps) {
  const id = useId()
  const noteId = `${id}-note`
  const note = error || hint
  return (
    <div className="flex flex-col gap-1.5 text-sm font-semibold">
      <label htmlFor={id}>{label}</label>
      {children({ id, 'aria-invalid': !!error, 'aria-describedby': note ? noteId : undefined })}
      {note && (
        <span id={noteId} className={`text-meta font-normal ${error ? 'text-danger' : 'text-ink-3'}`}>
          {note}
        </span>
      )}
    </div>
  )
}
