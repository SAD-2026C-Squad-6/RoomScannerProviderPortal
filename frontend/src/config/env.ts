/**
 * Runtime configuration read from Vite env vars (see .env.example).
 * Only this file touches import.meta.env; everything else imports `env`.
 */
export const env = {
  /** Base URL of the PP API Gateway. Relative in dev (Vite proxy), absolute in production builds. */
  apiBaseUrl: (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '/api/v1',
} as const
