import { homePath } from '@/config/routes'

/** Where the user was going before sign-in, kept in router state (never in the URL). */
export interface ReturnToState {
  returnTo?: string
}

/** Only safe in-app paths: never send the user to another site after sign-in. */
export function safeReturnTo(value: unknown): string {
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : homePath
}

const RETURN_KEY = 'rs-return-to'

/** Before leaving for Google: where to go after the round trip (router state doesn't survive it). */
export function rememberReturnTo(value: unknown): void {
  try {
    const path = safeReturnTo(value)
    if (path === homePath) sessionStorage.removeItem(RETURN_KEY)
    else sessionStorage.setItem(RETURN_KEY, path)
  } catch {
    // Storage blocked: the host lands on Today instead.
  }
}

export function readReturnTo(): string {
  try {
    return safeReturnTo(sessionStorage.getItem(RETURN_KEY))
  } catch {
    return homePath
  }
}
