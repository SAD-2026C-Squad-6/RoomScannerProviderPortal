import { useId, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { FormErrorSummary, PasswordField } from '@/headless'
import { Button, TextField } from '@/ui'

import { useRegister } from '../../hooks'
import { authCardStyles } from '../authCard.styles'
import { BusinessDetailsFields } from '../BusinessDetailsFields'

export interface RegisterFormProps {
  /** Called with the email the activation link went to. */
  onRegistered: (email: string) => void
  /** Above the fields, e.g. Sign up with Google and the "or" line. */
  before?: ReactNode
}

/** Create a host account (PP-REG-S01–S04, M01–M03). Exactly the fields the SRS lists, all required. */
export function RegisterForm({ onRegistered, before }: RegisterFormProps) {
  const { form, passwordRules, setCountry, emailTaken } = useRegister({ onRegistered })
  const { errors } = form
  const [showPasswords, setShowPasswords] = useState(false)
  const titleId = useId()

  return (
    <form noValidate aria-labelledby={titleId} onSubmit={form.handleSubmit} className={authCardStyles.card}>
      <h2 id={titleId} className={authCardStyles.title}>
        Create a host account
      </h2>
      {before}
      <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="create your account" message={form.formError} />
      <BusinessDetailsFields form={form} setCountry={setCountry} />
      <TextField
        label="Business email"
        type="email"
        size="lg"
        autoComplete="email"
        placeholder="hello@yourhomestay.com"
        error={
          errors.email &&
          (emailTaken ? (
            <>
              {errors.email} <Link to={paths.login}>Sign in instead</Link>
            </>
          ) : (
            errors.email
          ))
        }
        {...form.input('email')}
      />
      <PasswordField
        label="Password"
        size="lg"
        autoComplete="new-password"
        rules={passwordRules}
        visible={showPasswords}
        onVisibleChange={setShowPasswords}
        error={errors.password}
        {...form.input('password')}
      />
      <PasswordField
        label="Repeat password"
        size="lg"
        autoComplete="new-password"
        visible={showPasswords}
        hideToggle
        error={errors.repeatPassword}
        {...form.input('repeatPassword')}
      />
      <Button type="submit" size="xl" loading={form.submitting} loadingText="Creating your account…">
        Create account
      </Button>
      <p className={authCardStyles.footer}>
        Your business name is shown to guests. Email, phone and address stay private.
      </p>
    </form>
  )
}
