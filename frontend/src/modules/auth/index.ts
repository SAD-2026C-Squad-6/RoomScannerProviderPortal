/** Auth module public API. Other modules, pages and the app shell import only from here. */
export {
  ActivationStatus,
  AuthHero,
  AuthSplit,
  authCardColumn,
  authCardStyles,
  CheckEmail,
  CompleteProfileForm,
  GoogleCallback,
  GoogleSignInButton,
  LoginForm,
  RegisterForm,
  SessionGate,
  type ActivationStatusProps,
  type CheckEmailProps,
  type CompleteProfileFormProps,
  type GoogleCallbackProps,
  type GoogleSignInButtonProps,
  type LoginFormProps,
  type RegisterFormProps,
} from './components'
export { useAuthSession, useLogin, useLogout, useRestoreSession, type LoginProblem } from './hooks'
export type { AuthSession, AuthUser } from './types'
export { safeReturnTo, type ReturnToState } from './returnTo'
