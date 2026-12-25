import { Combobox, ComboboxButton, ComboboxInput, ComboboxOption, ComboboxOptions, Description, Field, Fieldset, Input, Label, Legend } from '@headlessui/react'
import { useMemo } from 'react'

import { ChevronDownIcon, controlStyles, fieldStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { useSearchableSelect } from '../SearchableSelect'
import { phoneStyles } from './PhoneField.styles'
import type { PhoneFieldProps } from './types'

/**
 * Phone number as a dial code plus digits (PP-REG-M03). The code is picked by typing a country
 * name or code ("viet", "+84"); the number takes digits without the country code.
 */
export function PhoneField({
  label,
  country,
  onCountryChange,
  number,
  onNumberChange,
  onNumberBlur,
  options,
  error,
  hint,
  size = 'md',
  id,
  disabled,
  placeholder = '912 345 678',
  className,
}: PhoneFieldProps) {
  const searchable = useMemo(
    () => options.map((option) => ({ value: option.country, label: option.countryName, description: option.dialCode, keywords: `${option.dialCode} ${option.country}` })),
    [options],
  )
  const { setQuery, matches, query } = useSearchableSelect(searchable, 60)
  const dialOf = (code: string | null) => options.find((option) => option.country === code)?.dialCode ?? ''

  return (
    <Fieldset disabled={disabled} className={cx(fieldStyles.root, className)}>
      <Legend className={fieldStyles.label}>{label}</Legend>
      <div className={phoneStyles.row}>
        <Field className={phoneStyles.code}>
          <Label className="sr-only">Country code</Label>
          <Combobox value={country} onChange={onCountryChange} onClose={() => setQuery('')}>
            <ComboboxInput
              className={cx(controlStyles(size), phoneStyles.codeInput)}
              displayValue={(code: string | null) => dialOf(code)}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="+00"
              autoComplete="off"
              aria-invalid={error && !country ? true : undefined}
            />
            <ComboboxButton className={phoneStyles.toggle} aria-label="Show country codes">
              <ChevronDownIcon size={16} />
            </ComboboxButton>
            <ComboboxOptions className={phoneStyles.options}>
              {matches.length === 0 && query.trim() ? (
                <div className={phoneStyles.empty}>No matches. Try the country name.</div>
              ) : (
                matches.map((option) => (
                  <ComboboxOption key={option.value} value={option.value} className={phoneStyles.option}>
                    <span>{option.label}</span>
                    <span className={phoneStyles.dial}>{option.description}</span>
                  </ComboboxOption>
                ))
              )}
            </ComboboxOptions>
          </Combobox>
          {/* A missing code is explained on the code field too; shown once, under the number. */}
          {error && !country && <Description hidden>{error}</Description>}
        </Field>
        <Field className="min-w-0 flex-1">
          <Label htmlFor={id} className="sr-only">
            Phone number
          </Label>
          <Input
            id={id}
            type="tel"
            inputMode="tel"
            autoComplete="tel-national"
            className={controlStyles(size)}
            value={number}
            onChange={(event) => onNumberChange(event.target.value)}
            onBlur={onNumberBlur}
            placeholder={placeholder}
            invalid={Boolean(error)}
          />
          {/* Inside the number's Field so Headless UI links them to the number input. */}
          {error && <Description className={fieldStyles.error}>{error}</Description>}
          {hint && <Description className={fieldStyles.hint}>{hint}</Description>}

        </Field>
      </div>
    </Fieldset>
  )
}
