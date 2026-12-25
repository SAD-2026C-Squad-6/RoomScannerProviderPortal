/** Auth module public API. Other modules, pages and the app shell import only from here. */
export { SessionGate } from './components'
export { useAuthSession, useLogout, useRestoreSession } from './hooks'
export type { AuthSession, AuthUser } from './types'
