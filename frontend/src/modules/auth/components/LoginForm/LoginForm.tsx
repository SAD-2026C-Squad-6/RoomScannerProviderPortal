import { useId, type ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { PasswordField } from '@/headless'
import { Button, Notice, TextField } from '@/ui'

import { useLogin } from '../../hooks'
import { authCardStyles } from '../authCard.styles'
import { LoginProblemNotice } from './LoginProblemNotice'

export interface LoginFormProps {
  /** Above the fields, e.g. Continue with Google and the "or" line. */
  before?: ReactNode
}

/** Sign in with email or phone and password (PP-LOGIN-S01, M02, U06). */
export function LoginForm({ before }: LoginFormProps) {
  const { form, problem, waiting, waitSeconds, sessionExpired, resend, resendActivation } = useLogin()
  const titleId = useId()

  return (
    <form noValidate aria-labelledby={titleId} onSubmit={form.handleSubmit} className={authCardStyles.card}>
      <h2 id={titleId} className={authCardStyles.title}>
        Sign in
      </h2>
      {sessionExpired && !problem && (
        <Notice tone="info">
          <strong>Your session ended.</strong> Sign in again to carry on where you were.
        </Notice>
      )}
      {before}
      {problem && <LoginProblemNotice problem={problem} waitSeconds={waitSeconds} resend={resend} onResend={() => void resendActivation()} />}
      <TextField
        label="Email or phone"
        size="lg"
        autoComplete="username"
        placeholder="you@yourhomestay.com or +84 …"
        hint="For a phone, start with the country code."
        error={form.errors.identifier}
        {...form.input('identifier')}
      />
      <PasswordField label="Password" size="lg" autoComplete="current-password" error={form.errors.password} {...form.input('password')} />
      <Button type="submit" size="xl" loading={form.submitting} loadingText="Signing in…" aria-disabled={waiting || undefined} disabled={waiting}>
        Sign in
      </Button>
      <p className={authCardStyles.footer}>
        No account yet? <Link to={paths.register}>Create a host account</Link>.
      </p>
    </form>
  )
}
