import { Combobox, ComboboxButton, ComboboxInput, ComboboxOption, ComboboxOptions, Description, Field, Label } from '@headlessui/react'

import { ChevronDownIcon, controlStyles, fieldStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { searchableSelectStyles } from './SearchableSelect.styles'
import type { SearchableSelectProps } from './types'
import { useSearchableSelect } from './useSearchableSelect'

/**
 * Type to filter a long list (countries, dial codes, cities), then pick with arrows and Enter
 * (Headless UI Combobox). Recognition rather than recall: users find "Việt Nam" by typing "viet".
 */
export function SearchableSelect<V>({
  value,
  onChange,
  options,
  label,
  hint,
  error,
  placeholder,
  emptyText = 'No matches. Check the spelling.',
  size = 'md',
  disabled,
  id,
  className,
  renderOption,
  maxResults,
}: SearchableSelectProps<V>) {
  const { query, setQuery, matches, labelOf } = useSearchableSelect(options, maxResults)

  return (
    <Field disabled={disabled} className={cx(fieldStyles.root, className)}>
      {/* A fixed id replaces Headless UI's, so point the label at it. */}
      <Label htmlFor={id} className={fieldStyles.label}>
        {label}
      </Label>
      <Combobox value={value} onChange={onChange} onClose={() => setQuery('')} immediate>
        <div className={searchableSelectStyles.wrap}>
          <ComboboxInput
            id={id}
            aria-invalid={error ? true : undefined}
            className={cx(controlStyles(size), searchableSelectStyles.inputPad)}
            displayValue={(current: V | null) => labelOf(current)}
            onChange={(event) => setQuery(event.target.value)}
            placeholder={placeholder}
            autoComplete="off"
          />
          <ComboboxButton className={searchableSelectStyles.toggle} aria-label={`Show ${label.toLowerCase()} options`}>
            <ChevronDownIcon size={16} />
          </ComboboxButton>
          <ComboboxOptions className={searchableSelectStyles.options}>
            {matches.length === 0 && query.trim() ? (
              <div className={searchableSelectStyles.empty}>{emptyText}</div>
            ) : (
              matches.map((option, index) => (
                <ComboboxOption key={`${index}-${option.label}`} value={option.value} disabled={option.disabled} className={searchableSelectStyles.option}>
                  {(state) =>
                    renderOption ? (
                      <>{renderOption(option, { selected: state.selected, focus: state.focus })}</>
                    ) : (
                      <>
                        <span>{option.label}</span>
                        {option.description && <span className={searchableSelectStyles.description}>{option.description}</span>}
                      </>
                    )
                  }
                </ComboboxOption>
              ))
            )}
          </ComboboxOptions>
        </div>
      </Combobox>
      {/* Headless UI links these to the input itself (aria-describedby), error first. */}
      {error && <Description className={fieldStyles.error}>{error}</Description>}
      {hint && <Description className={fieldStyles.hint}>{hint}</Description>}
    </Field>
  )
}
