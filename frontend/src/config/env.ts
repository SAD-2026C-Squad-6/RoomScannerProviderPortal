/**
 * Runtime configuration read from Vite env vars (see .env.example).
 * Only this file touches import.meta.env; everything else imports `env`.
 */

/**
 * VITE_API_MOCK=true answers every /api call in the browser with the mock backend (src/mocks),
 * so the app runs without the gateway. Never set it for a deployed build. Exported on its own so
 * the bundler drops the mock code from builds where it is false.
 */
export const API_MOCK = import.meta.env.VITE_API_MOCK === 'true'

export const env = {
  /**
   * Origin of the PP API Gateway, without a path: endpoint paths already start with /api/v1.
   * Empty in dev (same origin, Vite proxies /api). Absolute in production builds, e.g.
   * https://gateway.example.com.
   */
  gatewayUrl: ((import.meta.env.VITE_GATEWAY_URL as string | undefined) ?? '').replace(/\/+$/, ''),
  /** The client ID Google gave the project; Account uses the same one. Public: it shows in the address of Google's page. */
  googleClientId: (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined) ?? '',
  apiMock: API_MOCK,
} as const
