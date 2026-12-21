import { useId, useState } from 'react'

import { TextField, type TextFieldProps } from '@/ui'
import { cx } from '@/utils/cx'

import { passwordStyles } from './PasswordField.styles'

export interface PasswordRule {
  id: string
  label: string
  met: boolean
}

export interface PasswordFieldProps extends Omit<TextFieldProps, 'type' | 'endAdornment'> {
  /** Live checklist under the field (sign-up); left out on sign-in. */
  rules?: readonly PasswordRule[]
  /** Shared show/hide state, so "Repeat password" follows "Password". */
  visible?: boolean
  onVisibleChange?: (visible: boolean) => void
  /** Hide the Show button, e.g. on the repeat field when the first field controls both. */
  hideToggle?: boolean
}

/** Password input with a Show/Hide button and, on sign-up, the PP-REG-M01 rules as a checklist. */
export function PasswordField({ rules, visible, onVisibleChange, hideToggle, id, ...field }: PasswordFieldProps) {
  const [ownVisible, setOwnVisible] = useState(false)
  const shown = visible ?? ownVisible
  const generated = useId()
  const inputId = id ?? generated
  const rulesId = `${inputId}-rules`
  const setShown = (next: boolean) => {
    if (visible === undefined) setOwnVisible(next)
    onVisibleChange?.(next)
  }

  return (
    <>
      <TextField
        {...field}
        id={inputId}
        type={shown ? 'text' : 'password'}
        aria-describedby={rules ? rulesId : undefined}
        endAdornment={
          hideToggle ? undefined : (
            <button type="button" className={passwordStyles.toggle} aria-pressed={shown} aria-label="Show password" onClick={() => setShown(!shown)}>
              {shown ? 'Hide' : 'Show'}
            </button>
          )
        }
      />
      {rules && (
        <ul id={rulesId} className={passwordStyles.rules} aria-label="Password rules">
          {rules.map((rule) => (
            <li key={rule.id} className={cx(passwordStyles.rule, rule.met && passwordStyles.ruleMet)}>
              <span aria-hidden="true" className={cx(passwordStyles.dot, rule.met && passwordStyles.dotMet)} />
              {rule.label}
              <span className="sr-only">{rule.met ? ', done' : ', not yet'}</span>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}
