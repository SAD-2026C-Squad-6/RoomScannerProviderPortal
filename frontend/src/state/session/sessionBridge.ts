/**
 * Non-React access to the session, for the HTTP library (which runs outside React).
 *
 * - The access JWE lives only here, in memory: never in React state, localStorage or
 *   sessionStorage, so it is not exposed to other scripts through storage and not re-rendered.
 * - The refresh token is an HttpOnly cookie the SPA never sees.
 * - SessionProvider listens for 'expired' and dispatches session/ended, so the reducer stays
 *   the single source of truth for what the UI shows.
 */

export type SessionBridgeEvent = { type: 'expired' } | { type: 'tokenRefreshed' }

type Listener = (event: SessionBridgeEvent) => void

interface StoredToken {
  value: string
  /** Epoch ms. */
  expiresAt: number
}

let token: StoredToken | null = null
const listeners = new Set<Listener>()

export const sessionBridge = {
  getAccessToken(): string | null {
    return token?.value ?? null
  },

  /** True when the token is missing or expires within `skewMs` (default 15 s). */
  isAccessTokenExpiring(skewMs = 15_000, now = Date.now()): boolean {
    return token === null || token.expiresAt - skewMs <= now
  },

  setAccessToken(value: string, expiresInSeconds: number, now = Date.now()): void {
    token = { value, expiresAt: now + expiresInSeconds * 1000 }
  },

  clearAccessToken(): void {
    token = null
  },

  /** Called by the HTTP library after a refresh succeeds or finally fails. */
  notify(event: SessionBridgeEvent): void {
    if (event.type === 'expired') token = null
    listeners.forEach((listener) => listener(event))
  },

  subscribe(listener: Listener): () => void {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
}
