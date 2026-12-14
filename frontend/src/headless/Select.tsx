import { Field, Label, Listbox, ListboxButton, ListboxOption, ListboxOptions } from '@headlessui/react'
import type { ReactNode } from 'react'

export interface SelectClassNames {
  root?: string
  label?: string
  wrapper?: string
  button?: string
  value?: string
  options?: string
  option?: string
}

export interface SelectProps<T> {
  label: ReactNode
  options: readonly T[]
  value: T
  onChange: (value: T) => void
  getLabel: (option: T) => string
  getKey: (option: T) => string
  renderOption?: (option: T, state: { focus: boolean; selected: boolean }) => ReactNode
  renderButtonIcon?: () => ReactNode
  disabled?: boolean
  classNames?: SelectClassNames
}

/** Single-value select built on Headless UI Listbox. Keyboard navigation and ARIA wiring come from Headless UI. */
export function Select<T>({
  label,
  options,
  value,
  onChange,
  getLabel,
  getKey,
  renderOption,
  renderButtonIcon,
  disabled,
  classNames = {},
}: SelectProps<T>) {
  return (
    <Field className={classNames.root} disabled={disabled}>
      <Label className={classNames.label}>{label}</Label>
      <div className={classNames.wrapper}>
        <Listbox value={value} onChange={onChange} by={(a: T, b: T) => getKey(a) === getKey(b)}>
          <ListboxButton className={classNames.button}>
            <span className={classNames.value}>{getLabel(value)}</span>
            {renderButtonIcon?.()}
          </ListboxButton>
          <ListboxOptions className={classNames.options}>
            {options.map((o) => (
              <ListboxOption key={getKey(o)} value={o} className={classNames.option}>
                {(state) => <>{renderOption ? renderOption(o, state) : getLabel(o)}</>}
              </ListboxOption>
            ))}
          </ListboxOptions>
        </Listbox>
      </div>
    </Field>
  )
}
