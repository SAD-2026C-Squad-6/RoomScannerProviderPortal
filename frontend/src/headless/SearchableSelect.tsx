import { Combobox, ComboboxButton, ComboboxInput, ComboboxOption, ComboboxOptions, Field, Label } from '@headlessui/react'
import { useState, type ReactNode } from 'react'

export interface SearchableSelectProps<T> {
  label: ReactNode
  options: readonly T[]
  value: T | null
  onChange: (value: T | null) => void
  /** Text shown in the input and used for searching. */
  getLabel: (option: T) => string
  getKey: (option: T) => string
  /** Option content; defaults to `getLabel(option)`. */
  renderOption?: (option: T, state: { focus: boolean; selected: boolean }) => ReactNode
  /** Shown when the search matches nothing. */
  renderEmpty?: () => ReactNode
  /** Content of a toggle button after the input (e.g. a chevron); no button when omitted. */
  renderButton?: () => ReactNode
  placeholder?: string
  disabled?: boolean
  classNames?: { root?: string; label?: string; input?: string; button?: string; options?: string; option?: string; empty?: string }
}

/** Searchable single select (city, country, room, policy). Keyboard selection comes from Headless UI. */
export function SearchableSelect<T>({
  label,
  options,
  value,
  onChange,
  getLabel,
  getKey,
  renderOption,
  renderEmpty,
  renderButton,
  placeholder,
  disabled,
  classNames = {},
}: SearchableSelectProps<T>) {
  const [query, setQuery] = useState('')
  const needle = query.trim().toLowerCase()
  const matches = needle ? options.filter((o) => getLabel(o).toLowerCase().includes(needle)) : options

  return (
    <Field className={classNames.root} disabled={disabled}>
      <Label className={classNames.label}>{label}</Label>
      <Combobox
        immediate
        value={value}
        onChange={onChange}
        onClose={() => setQuery('')}
        by={(a: T | null, b: T | null) => (a && b ? getKey(a) === getKey(b) : a === b)}
      >
        <ComboboxInput
          className={classNames.input}
          placeholder={placeholder}
          displayValue={(o: T | null) => (o ? getLabel(o) : '')}
          onChange={(e) => setQuery(e.target.value)}
        />
        {renderButton && <ComboboxButton className={classNames.button}>{renderButton()}</ComboboxButton>}
        <ComboboxOptions className={classNames.options}>
          {matches.map((o) => (
            <ComboboxOption key={getKey(o)} value={o} className={classNames.option}>
              {(state) => <>{renderOption ? renderOption(o, state) : getLabel(o)}</>}
            </ComboboxOption>
          ))}
          {matches.length === 0 && renderEmpty && <div className={classNames.empty}>{renderEmpty()}</div>}
        </ComboboxOptions>
      </Combobox>
    </Field>
  )
}
