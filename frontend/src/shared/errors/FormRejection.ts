import { isApiError } from '@/shared/http/ApiError'

/**
 * A server refusal already translated to the form's own field names. Services throw it so hooks
 * never see wire field names or error codes (a renamed backend field changes only the service).
 */
export class FormRejection extends Error {
  readonly fields: Record<string, string>
  readonly formMessage?: string
  /** The module's name for the refusal, e.g. "email-taken", for extra UI such as a sign-in link. */
  readonly reason?: string

  constructor(init: { fields?: Record<string, string>; formMessage?: string; reason?: string; cause?: unknown }) {
    super(init.formMessage ?? 'The form was refused.', { cause: init.cause })
    this.name = 'FormRejection'
    this.fields = init.fields ?? {}
    this.formMessage = init.formMessage
    this.reason = init.reason
  }
}

export interface RejectionRules {
  /** Wire field → form field, e.g. { residenceCountry: 'country' }. Unlisted fields keep their name. */
  fieldNames?: Record<string, string>
  /** Error code → what the form shows, e.g. EMAIL_TAKEN → a message under email. */
  codes?: Record<string, { field?: string; message: string; reason?: string }>
}

/**
 * Turns a validation or known refusal into a FormRejection; anything else (offline, server down)
 * is returned unchanged for the generic handling.
 */
export function toFormRejection(error: unknown, { fieldNames = {}, codes = {} }: RejectionRules = {}): unknown {
  if (!isApiError(error)) return error
  const known = codes[error.code]
  if (known)
    return new FormRejection({
      fields: known.field ? { [known.field]: known.message } : {},
      formMessage: known.field ? undefined : known.message,
      reason: known.reason,
      cause: error,
    })
  if (!error.isValidation || error.issues.length === 0) return error
  const fields: Record<string, string> = {}
  let formMessage: string | undefined
  for (const { field, issue } of error.issues) {
    if (field === 'request') formMessage = issue
    else fields[fieldNames[field] ?? field] = issue
  }
  return new FormRejection({ fields, formMessage, cause: error })
}
