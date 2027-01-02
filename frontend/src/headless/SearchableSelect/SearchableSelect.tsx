import { useId } from 'react'

import { ChevronDownIcon, controlStyles, fieldStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { useCombobox } from '../primitives'
import { searchableSelectStyles } from './SearchableSelect.styles'
import type { SearchableSelectProps } from './types'
import { useSearchableSelect } from './useSearchableSelect'

/**
 * Type to filter a long list (countries, dial codes, cities), then pick with arrows and Enter
 * (combobox pattern, see primitives/useCombobox). Recognition rather than recall: users find
 * "Việt Nam" by typing "viet".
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
  const generatedId = useId()
  const inputId = id ?? `${generatedId}input`
  const errorId = `${generatedId}error`
  const hintId = `${generatedId}hint`
  const describedBy = [error && errorId, hint && hintId].filter(Boolean).join(' ') || undefined
  const { query, setQuery, matches, labelOf } = useSearchableSelect(options, maxResults)
  const combobox = useCombobox({ value, onChange, options: matches, displayValue: labelOf, onQueryChange: setQuery, onClose: () => setQuery('') })

  return (
    <div className={cx(fieldStyles.root, className)}>
      <label htmlFor={inputId} className={fieldStyles.label}>
        {label}
      </label>
      <div className={searchableSelectStyles.wrap}>
        <input
          {...combobox.inputProps}
          id={inputId}
          disabled={disabled}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy}
          className={cx(controlStyles(size), searchableSelectStyles.inputPad)}
          placeholder={placeholder}
        />
        <button {...combobox.buttonProps} disabled={disabled} className={searchableSelectStyles.toggle} aria-label={`Show ${label.toLowerCase()} options`}>
          <ChevronDownIcon size={16} />
        </button>
        {combobox.open && (
          <div {...combobox.listProps} aria-label={label} className={searchableSelectStyles.options}>
            {matches.length === 0 && query.trim() ? (
              <div className={searchableSelectStyles.empty}>{emptyText}</div>
            ) : (
              matches.map((option, index) => {
                const props = combobox.optionProps(index)
                return (
                  <div key={`${index}-${option.label}`} {...props} className={searchableSelectStyles.option}>
                    {renderOption ? (
                      renderOption(option, { selected: props['aria-selected'], focus: index === combobox.active })
                    ) : (
                      <>
                        <span>{option.label}</span>
                        {option.description && <span className={searchableSelectStyles.description}>{option.description}</span>}
                      </>
                    )}
                  </div>
                )
              })
            )}
          </div>
        )}
      </div>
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
  )
}
