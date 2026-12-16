/**
 * Runtime configuration read from Vite env vars (see .env.example).
 * Only this file touches import.meta.env; everything else imports `env`.
 */
export const env = {
  /**
   * Origin of the PP API Gateway, without a path: endpoint paths already start with /api/v1.
   * Empty in dev (same origin, Vite proxies /api). Absolute in production builds, e.g.
   * https://gateway.example.com.
   */
  gatewayUrl: ((import.meta.env.VITE_GATEWAY_URL as string | undefined) ?? '').replace(/\/+$/, ''),
} as const
