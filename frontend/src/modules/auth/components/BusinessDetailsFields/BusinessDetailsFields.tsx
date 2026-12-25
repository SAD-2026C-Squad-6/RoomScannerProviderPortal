import { countries } from '@/config/countries'
import { PhoneField, SearchableSelect, type DialCodeOption, type SearchableOption, type UseFormResult } from '@/headless'
import { TextField } from '@/ui'

import type { BusinessDetailsValues } from '../../hooks'
import { authCardStyles } from '../authCard.styles'

const countryOptions: readonly SearchableOption<string>[] = countries.map((country) => ({ value: country.code, label: country.name, keywords: country.code }))
const dialCodeOptions: readonly DialCodeOption[] = countries.map((country) => ({ country: country.code, countryName: country.name, dialCode: country.dialCode }))

export interface BusinessDetailsFieldsProps<V extends BusinessDetailsValues> {
  form: UseFormResult<V>
  setCountry: (country: string | null) => void
}

/** Business name, country of residence, phone and address: sign-up and Google sign-up (PP-REG-S01, S04, M03). */
export function BusinessDetailsFields<V extends BusinessDetailsValues>({ form, setCountry }: BusinessDetailsFieldsProps<V>) {
  // The form's own field names; the generic form API types them as keys of V.
  const f = form as unknown as UseFormResult<BusinessDetailsValues>
  const { values, errors } = f
  return (
    <>
      <TextField label="Business name" size="lg" autoComplete="organization" placeholder="Sunrise Homestay" error={errors.companyName} {...f.input('companyName')} />
      <div className={authCardStyles.pair}>
        <SearchableSelect
          label="Country of residence"
          size="lg"
          id={f.idOf('country')}
          options={countryOptions}
          value={values.country}
          onChange={(country) => {
            setCountry(country)
            f.touch('country')
          }}
          placeholder="Type to search"
          emptyText="No country matches. Try its English name."
          hint="Where your business is registered. It can differ from your phone code and from where your rooms are."
          error={errors.country}
        />
        <PhoneField
          label="Phone"
          size="lg"
          id={f.idOf('phoneNumber')}
          options={dialCodeOptions}
          country={values.dialCountry}
          onCountryChange={(dialCountry) => f.setValue('dialCountry', dialCountry)}
          number={values.phoneNumber}
          onNumberChange={(phoneNumber) => f.setValue('phoneNumber', phoneNumber)}
          onNumberBlur={() => f.touch('phoneNumber')}
          error={errors.phoneNumber}
        />
      </div>
      <TextField label="Business address" size="lg" autoComplete="street-address" placeholder="12 Tran Hung Dao, Da Lat" error={errors.address} {...f.input('address')} />
    </>
  )
}
