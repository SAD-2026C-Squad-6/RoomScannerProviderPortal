import { Field, Label, Listbox, ListboxButton, ListboxOption, ListboxOptions } from '@headlessui/react'

import { ChevronDownIcon } from '@/ui'
import { cx } from '@/utils/cx'

import { selectStyles } from './Select.styles'
import type { SelectProps } from './types'
import { useSelect } from './useSelect'

/**
 * Single choice from a short list, with arrow-key navigation, type-ahead and Escape (Headless UI
 * Listbox). The pill variant is the design's filter control; the field variant sits in forms.
 */
export function Select<V>({
  value,
  onChange,
  options,
  label,
  variant = 'field',
  hideLabel = false,
  placeholder = 'Choose…',
  disabled,
  renderOption,
  align = 'left',
  className,
  isEqual,
}: SelectProps<V>) {
  const { selectedLabel } = useSelect(options, value, isEqual)
  const by = isEqual ? (a: V, b: V) => isEqual(a, b) : undefined

  const menu = (
    <ListboxOptions className={cx(selectStyles.options, align === 'right' ? selectStyles.alignRight : selectStyles.alignLeft)}>
      {options.map((option, index) => (
        <ListboxOption key={`${index}-${option.label}`} value={option.value} disabled={option.disabled} className={selectStyles.option}>
          {(state) =>
            renderOption ? (
              <>{renderOption(option, { selected: state.selected, focus: state.focus })}</>
            ) : (
              <>
                <span>{option.label}</span>
                {option.description && <span className={selectStyles.description}>{option.description}</span>}
              </>
            )
          }
        </ListboxOption>
      ))}
    </ListboxOptions>
  )

  if (variant === 'pill') {
    return (
      <Listbox value={value} onChange={onChange} disabled={disabled} by={by}>
        <div className={cx(selectStyles.root, className)}>
          <ListboxButton className={selectStyles.pillButton}>
            {({ open }) => (
              <>
                <span className={selectStyles.pillLabel}>{label}</span>
                <span className={cx(selectStyles.pillValue, !selectedLabel && selectStyles.placeholder)}>{selectedLabel ?? placeholder}</span>
                <ChevronDownIcon size={14} strokeWidth={2.4} className={selectStyles.chevron} data-open={open ? '' : undefined} />
              </>
            )}
          </ListboxButton>
          {menu}
        </div>
      </Listbox>
    )
  }

  return (
    <Field disabled={disabled} className={cx(selectStyles.root, 'w-full', className)}>
      <Label className={hideLabel ? 'sr-only' : selectStyles.fieldLabel}>{label}</Label>
      <Listbox value={value} onChange={onChange} by={by}>
        <ListboxButton className={selectStyles.fieldButton}>
          {({ open }) => (
            <>
              <span className={cx('min-w-0 truncate', !selectedLabel && selectStyles.placeholder)}>{selectedLabel ?? placeholder}</span>
              <ChevronDownIcon size={16} className={selectStyles.chevron} data-open={open ? '' : undefined} />
            </>
          )}
        </ListboxButton>
        {menu}
      </Listbox>
    </Field>
  )
}
