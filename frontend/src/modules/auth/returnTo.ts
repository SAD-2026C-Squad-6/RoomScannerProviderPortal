import { homePath } from '@/config/routes'

/** Where the user was going before sign-in, kept in router state (never in the URL). */
export interface ReturnToState {
  returnTo?: string
}

/** Only safe in-app paths: never send the user to another site after sign-in. */
export function safeReturnTo(value: unknown): string {
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : homePath
}
