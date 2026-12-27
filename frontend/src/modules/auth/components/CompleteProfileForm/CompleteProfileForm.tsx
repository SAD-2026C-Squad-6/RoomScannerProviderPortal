import { useId } from 'react'
import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { FormErrorSummary } from '@/headless'
import { Button, buttonStyles, GoogleIcon, PageMessage } from '@/ui'

import { useCompleteGoogleSignup, useGoogleSignInLink } from '../../hooks'
import { readReturnTo } from '../../returnTo'
import { authCardStyles } from '../authCard.styles'
import { BusinessDetailsFields } from '../BusinessDetailsFields'

export interface CompleteProfileFormProps {
  /** After Cancel: the sign-up is dropped. */
  onCancel: () => void
}

/** "Finish setting up" after a first Google sign-in: the details Google doesn't give, no password, then signing in (PP-REG-U02). */
export function CompleteProfileForm({ onCancel }: CompleteProfileFormProps) {
  const { form, email, registered, setCountry, cancel } = useCompleteGoogleSignup()
  const signIn = useGoogleSignInLink('sign-in', readReturnTo())
  const titleId = useId()

  if (!email)
    return (
      <PageMessage
        titleAs="h2"
        eyebrow="Google sign-up"
        title="This sign-up step has ended"
        actions={
          <Link to={paths.register} className={buttonStyles({ size: 'lg' })}>
            Start again
          </Link>
        }
      >
        It runs out after 10 minutes, or when the tab is closed. Sign up with Google again to carry on.
      </PageMessage>
    )

  if (registered)
    return (
      <PageMessage
        titleAs="h2"
        eyebrow="Google sign-up"
        title="Your account is ready"
        tone="success"
        focusTitle
        actions={
          <a href={signIn.href} onClick={signIn.onClick} className={buttonStyles({ size: 'lg' })}>
            Continue with Google
          </a>
        }
      >
        <p className="m-0">
          Continue with Google once more to sign in. Choose <strong>{email}</strong> when Google asks.
        </p>
      </PageMessage>
    )

  return (
    <form noValidate aria-labelledby={titleId} onSubmit={form.handleSubmit} className={authCardStyles.card}>
      <h2 id={titleId} className={authCardStyles.title}>
        Finish setting up
      </h2>
      <p className="m-0 flex items-start gap-2.5 rounded-panel bg-sunken px-4 py-3.5 text-sm leading-normal">
        <GoogleIcon className="mt-0.5 shrink-0" />
        <span>
          Signed up with Google as <strong>{email}</strong>. Add your business so guests can find you.
        </span>
      </p>
      <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="finish setting up" message={form.formError} />
      <BusinessDetailsFields form={form} setCountry={setCountry} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" size="xl" className="flex-1" loading={form.submitting} loadingText="Finishing…">
          Finish setup
        </Button>
        <Button
          variant="secondary"
          size="xl"
          onClick={() => {
            cancel()
            onCancel()
          }}
        >
          Cancel
        </Button>
      </div>
      <p className={authCardStyles.footer}>Your business name is shown to guests. Email, phone and address stay private.</p>
    </form>
  )
}
