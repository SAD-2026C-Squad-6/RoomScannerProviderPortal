import { ApiErrorCode, isApiError, type ApiError } from '@/shared/http/ApiError'

import { FormRejection } from './FormRejection'

export type UserErrorKind =
  | 'validation'
  | 'not-found'
  | 'stale'
  | 'conflict'
  | 'signed-out'
  | 'forbidden'
  | 'rate-limited'
  | 'unavailable'
  | 'offline'
  | 'timeout'
  | 'server'
  | 'file'
  | 'cancelled'
  | 'unknown'

/** What a page shows for a failure: plain words, never raw codes (Nielsen 9). */
export interface UserError {
  kind: UserErrorKind
  title: string
  message: string
  /** Messages for form fields, keyed by the request's field names. */
  fields: Record<string, string>
  /** Offer "Try again": the same request may work later. */
  retryable: boolean
  /** Support reference (the request's correlation id), shown on server errors. */
  reference?: string
  retryAfterSeconds?: number
  /** Latest data sent with a conflict, to reload the form from. */
  current?: unknown
  /** The original error, for logging. */
  cause: unknown
}

export interface UserErrorContext {
  /** What the page is about, e.g. "room" → "This room isn’t in your catalogue". */
  subject?: string
}

function seconds(value: number | undefined) {
  if (!value) return 'a moment'
  return value === 1 ? '1 second' : `${value} seconds`
}

function fromApiError(error: ApiError, { subject = 'page' }: UserErrorContext): Omit<UserError, 'cause'> {
  const base = { fields: {}, retryable: false, reference: error.reference, retryAfterSeconds: error.retryAfterSeconds }
  const fields = Object.fromEntries(Object.entries(error.fieldErrors).filter(([field]) => field !== 'request' && field !== 'version'))

  if (error.kind === 'aborted') return { ...base, kind: 'cancelled', title: 'Cancelled', message: 'The request was cancelled.' }
  if (error.kind === 'network')
    return { ...base, kind: 'offline', retryable: true, title: 'You seem to be offline', message: 'Check your connection, then try again.' }
  if (error.kind === 'timeout')
    return { ...base, kind: 'timeout', retryable: true, title: 'That took too long', message: 'The service is slow to answer. Try again in a minute.' }
  if (error.kind === 'invalid-response')
    return { ...base, kind: 'server', retryable: true, title: 'Something went wrong on our side', message: 'The reply could not be read. Try again.' }

  if (error.isVersionConflict)
    return {
      ...base,
      kind: 'stale',
      current: error.current,
      title: `Someone saved this ${subject} while you were editing.`,
      message: 'Your changes aren’t saved. Load the latest version, then make your change again.',
    }

  switch (error.code) {
    case ApiErrorCode.LIMIT_REACHED:
    case ApiErrorCode.IMAGE_LIMIT_REACHED:
      return { ...base, kind: 'file', title: 'Photo limit reached', message: 'A room can have 10 photos. Remove one to add another.' }
    case ApiErrorCode.FILE_TOO_LARGE:
    case ApiErrorCode.PAYLOAD_TOO_LARGE:
      return { ...base, kind: 'file', title: 'File too large', message: 'The file is over 5 MB.' }
    case ApiErrorCode.UNSUPPORTED_FILE:
    case ApiErrorCode.UNSUPPORTED_MEDIA_TYPE:
      return { ...base, kind: 'file', title: 'File type not supported', message: 'Use a JPEG or PNG.' }
    case ApiErrorCode.AUTH_UNAVAILABLE:
      // PP-LOGIN-U06: the sign-in service is down, which is not the same as a wrong password.
      return {
        ...base,
        kind: 'unavailable',
        retryable: true,
        title: 'Sign-in is unavailable right now',
        message: 'Your details may be fine. We can’t check them at the moment. Try again in a minute.',
      }
    case ApiErrorCode.PARTNER_UNAVAILABLE:
      return { ...base, kind: 'unavailable', retryable: true, title: 'Can’t load this right now', message: 'Another service didn’t answer. Try again in a minute.' }
  }

  if (error.isValidation)
    return {
      ...base,
      kind: 'validation',
      fields,
      title: 'Check the highlighted fields',
      message: error.fieldErrors.request ?? (Object.keys(fields).length ? 'Some details need fixing.' : error.message),
    }
  if (error.isUnauthorized) return { ...base, kind: 'signed-out', title: 'You’ve been signed out', message: 'Your session ended. Sign in again to carry on.' }
  if (error.status === 403) return { ...base, kind: 'forbidden', title: 'You can’t do that', message: 'Your account doesn’t have access to this.' }
  if (error.isNotFound)
    return {
      ...base,
      kind: 'not-found',
      title: `This ${subject} isn’t in your catalogue`,
      message: 'The link may be wrong, or it belongs to another account.',
    }
  if (error.isConflict) return { ...base, kind: 'conflict', title: 'That can’t be done right now', message: error.message }
  if (error.isRateLimited)
    return { ...base, kind: 'rate-limited', retryable: true, title: 'Too many tries', message: `Wait ${seconds(error.retryAfterSeconds)} and try again.` }
  if (error.isUnavailable)
    return { ...base, kind: 'unavailable', retryable: true, title: 'The service isn’t answering', message: 'Try again in a minute. Nothing you entered is lost.' }
  if (error.status >= 500)
    return { ...base, kind: 'server', retryable: true, title: 'Something went wrong on our side', message: 'Your last change may not be saved. Try again.' }
  return { ...base, kind: 'unknown', retryable: true, title: 'Something went wrong', message: error.message }
}

/** Turns anything a hook catches into words for the page. */
export function toUserError(error: unknown, context: UserErrorContext = {}): UserError {
  if (isApiError(error)) return { ...fromApiError(error, context), cause: error }
  return { kind: 'unknown', title: 'Something went wrong', message: 'Try again. If it keeps happening, reload the page.', fields: {}, retryable: true, cause: error }
}

/** For useForm's mapError: field messages under fields, and one line for the rest. */
export function toSubmitFailure(error: unknown, context: UserErrorContext = {}): { fields: Record<string, string>; message?: string } {
  if (error instanceof FormRejection) return { fields: error.fields, message: error.formMessage }
  const user = toUserError(error, context)
  const hasFields = Object.keys(user.fields).length > 0
  if (user.kind === 'validation' && hasFields) return { fields: user.fields }
  return { fields: user.fields, message: user.kind === 'validation' ? user.message : `${user.title}. ${user.message}`.replace('.. ', '. ') }
}

export function isCancelled(error: unknown): boolean {
  return isApiError(error) && error.kind === 'aborted'
}
