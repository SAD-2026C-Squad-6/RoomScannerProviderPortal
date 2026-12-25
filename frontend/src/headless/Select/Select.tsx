import { ChevronDownIcon } from '@/ui'
import { cx } from '@/utils/cx'

import { useListbox } from '../primitives'
import { selectStyles } from './Select.styles'
import type { SelectProps } from './types'
import { useSelect } from './useSelect'

/**
 * Single choice from a short list, with arrow-key navigation, type-ahead and Escape (listbox
 * pattern, see primitives/useListbox). The pill variant is the design's filter control; the field
 * variant sits in forms.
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
  const listbox = useListbox({ options, value, onChange, isEqual, disabled })
  const { open } = listbox

  const menu = open && (
    <div {...listbox.listProps} className={cx(selectStyles.options, align === 'right' ? selectStyles.alignRight : selectStyles.alignLeft)}>
      {options.map((option, index) => {
        const props = listbox.optionProps(index)
        return (
          <div key={`${index}-${option.label}`} {...props} className={selectStyles.option}>
            {renderOption ? (
              renderOption(option, { selected: props['aria-selected'], focus: index === listbox.active })
            ) : (
              <>
                <span>{option.label}</span>
                {option.description && <span className={selectStyles.description}>{option.description}</span>}
              </>
            )}
          </div>
        )
      })}
    </div>
  )

  if (variant === 'pill') {
    return (
      <div className={cx(selectStyles.root, className)}>
        <button {...listbox.buttonProps} className={selectStyles.pillButton}>
          <span className={selectStyles.pillLabel}>{label}</span>
          <span className={cx(selectStyles.pillValue, !selectedLabel && selectStyles.placeholder)}>{selectedLabel ?? placeholder}</span>
          <ChevronDownIcon size={14} strokeWidth={2.4} className={selectStyles.chevron} data-open={open ? '' : undefined} />
        </button>
        {menu}
      </div>
    )
  }

  return (
    <div className={cx(selectStyles.root, 'w-full', className)}>
      {/* A label can name a button; clicking it focuses the button rather than opening the list. */}
      <label
        id={listbox.ids.label}
        htmlFor={listbox.ids.button}
        className={hideLabel ? 'sr-only' : selectStyles.fieldLabel}
        onClick={(event) => {
          event.preventDefault()
          listbox.buttonRef.current?.focus()
        }}
      >
        {label}
      </label>
      <button {...listbox.buttonProps} aria-labelledby={`${listbox.ids.label} ${listbox.ids.button}`} className={selectStyles.fieldButton}>
        <span className={cx('min-w-0 truncate', !selectedLabel && selectStyles.placeholder)}>{selectedLabel ?? placeholder}</span>
        <ChevronDownIcon size={16} className={selectStyles.chevron} data-open={open ? '' : undefined} />
      </button>
      {menu}
    </div>
  )
}
