/** Auth module public API. Other modules, pages and the app shell import only from here. */
export { authCardStyles, LoginForm, SessionGate, type LoginFormProps } from './components'
export { useAuthSession, useLogin, useLogout, useRestoreSession, type LoginProblem } from './hooks'
export type { AuthSession, AuthUser } from './types'
export { safeReturnTo, type ReturnToState } from './returnTo'
