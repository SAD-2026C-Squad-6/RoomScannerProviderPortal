import { useId, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { countries } from '@/config/countries'
import { paths } from '@/config/routes'
import { FormErrorSummary, PasswordField, PhoneField, SearchableSelect, type DialCodeOption, type SearchableOption } from '@/headless'
import { Button, TextField } from '@/ui'

import { useRegister } from '../../hooks'
import { authCardStyles } from '../authCard.styles'

const countryOptions: readonly SearchableOption<string>[] = countries.map((country) => ({ value: country.code, label: country.name, keywords: country.code }))
const dialCodeOptions: readonly DialCodeOption[] = countries.map((country) => ({ country: country.code, countryName: country.name, dialCode: country.dialCode }))

export interface RegisterFormProps {
  /** Called with the email the activation link went to. */
  onRegistered: (email: string) => void
  /** Above the fields, e.g. Sign up with Google and the "or" line. */
  before?: ReactNode
}

/** Create a host account (PP-REG-S01–S04, M01–M03). Exactly the fields the SRS lists, all required. */
export function RegisterForm({ onRegistered, before }: RegisterFormProps) {
  const { form, passwordRules, setCountry, emailTaken } = useRegister({ onRegistered })
  const { values, errors } = form
  const [showPasswords, setShowPasswords] = useState(false)
  const titleId = useId()

  return (
    <form noValidate aria-labelledby={titleId} onSubmit={form.handleSubmit} className={authCardStyles.card}>
      <h2 id={titleId} className={authCardStyles.title}>
        Create a host account
      </h2>
      {before}
      <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="create your account" message={form.formError} />
      <TextField label="Business name" size="lg" autoComplete="organization" placeholder="Sunrise Homestay" error={errors.companyName} {...form.input('companyName')} />
      <div className={authCardStyles.pair}>
        <SearchableSelect
          label="Country of residence"
          size="lg"
          id={form.idOf('country')}
          options={countryOptions}
          value={values.country}
          onChange={(country) => {
            setCountry(country)
            form.touch('country')
          }}
          placeholder="Type to search"
          emptyText="No country matches. Try its English name."
          hint="Where your business is registered. It can differ from your phone code and from where your rooms are."
          error={errors.country}
        />
        <PhoneField
          label="Phone"
          size="lg"
          id={form.idOf('phoneNumber')}
          options={dialCodeOptions}
          country={values.dialCountry}
          onCountryChange={(dialCountry) => form.setValue('dialCountry', dialCountry)}
          number={values.phoneNumber}
          onNumberChange={(phoneNumber) => form.setValue('phoneNumber', phoneNumber)}
          onNumberBlur={() => form.touch('phoneNumber')}
          error={errors.phoneNumber}
        />
      </div>
      <TextField label="Business address" size="lg" autoComplete="street-address" placeholder="12 Tran Hung Dao, Da Lat" error={errors.address} {...form.input('address')} />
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
        Your business name is shown to guests. Email, phone and address stay private. Already have an account? <Link to={paths.login}>Sign in</Link>.
      </p>
    </form>
  )
}
