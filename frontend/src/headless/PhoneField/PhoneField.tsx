import { useId, useMemo } from 'react'

import { ChevronDownIcon, controlStyles, fieldStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { useCombobox } from '../primitives'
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
  const generatedId = useId()
  const numberId = id ?? `${generatedId}number`
  const codeId = `${generatedId}code`
  const legendId = `${generatedId}legend`
  const errorId = `${generatedId}error`
  const hintId = `${generatedId}hint`
  const searchable = useMemo(
    () => options.map((option) => ({ value: option.country, label: option.countryName, description: option.dialCode, keywords: `${option.dialCode} ${option.country}` })),
    [options],
  )
  const { setQuery, matches, query } = useSearchableSelect(searchable, 60)
  const dialOf = (code: string | null) => options.find((option) => option.country === code)?.dialCode ?? ''
  const combobox = useCombobox({ value: country, onChange: onCountryChange, options: matches, displayValue: dialOf, onQueryChange: setQuery, onClose: () => setQuery('') })
  const numberDescribedBy = [error && errorId, hint && hintId].filter(Boolean).join(' ') || undefined

  return (
    <fieldset disabled={disabled} aria-labelledby={legendId} className={cx(fieldStyles.root, className)}>
      {/* A div rather than <legend>, so it stays a flex item and keeps the field's spacing. */}
      <div id={legendId} className={fieldStyles.label}>
        {label}
      </div>
      <div className={phoneStyles.row}>
        <div className={phoneStyles.code}>
          <label htmlFor={codeId} className="sr-only">
            Country code
          </label>
          <input
            {...combobox.inputProps}
            id={codeId}
            className={cx(controlStyles(size), phoneStyles.codeInput)}
            placeholder="+00"
            aria-invalid={error && !country ? true : undefined}
            // A missing code is explained on the code field too; the message shows once, under the number.
            aria-describedby={error && !country ? errorId : undefined}
          />
          <button {...combobox.buttonProps} className={phoneStyles.toggle} aria-label="Show country codes">
            <ChevronDownIcon size={16} />
          </button>
          {combobox.open && (
            <div {...combobox.listProps} aria-label="Country codes" className={phoneStyles.options}>
              {matches.length === 0 && query.trim() ? (
                <div className={phoneStyles.empty}>No matches. Try the country name.</div>
              ) : (
                matches.map((option, index) => (
                  <div key={option.value} {...combobox.optionProps(index)} className={phoneStyles.option}>
                    <span>{option.label}</span>
                    <span className={phoneStyles.dial}>{option.description}</span>
                  </div>
                ))
              )}
            </div>
          )}
        </div>
        <div className="min-w-0 flex-1">
          <label htmlFor={numberId} className="sr-only">
            Phone number
          </label>
          <input
            id={numberId}
            type="tel"
            inputMode="tel"
            autoComplete="tel-national"
            className={controlStyles(size)}
            value={number}
            onChange={(event) => onNumberChange(event.target.value)}
            onBlur={onNumberBlur}
            placeholder={placeholder}
            aria-invalid={error ? true : undefined}
            aria-describedby={numberDescribedBy}
          />
          {error && (
            <p id={errorId} className={fieldStyles.error}>
              {error}
            </p>
          )}
          {hint && (
            <p id={hintId} className={fieldStyles.hint}>
              {hint}
            </p>
          )}
        </div>
      </div>
    </fieldset>
  )
}
