import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react'

import type { FormErrors, FormValues, InputBinding, SubmitFailure, UseFormOptions, UseFormResult } from './types'

const defaultMapError = (): SubmitFailure => ({ message: 'That did not go through. Check your connection and try again.' })

function runValidators<V extends FormValues>(values: V, validators: UseFormOptions<V>['validators']): FormErrors<V> {
  const errors: FormErrors<V> = {}
  if (!validators) return errors
  for (const name of Object.keys(validators) as Array<keyof V>) {
    const message = validators[name]?.(values[name], values)
    if (message) errors[name] = message
  }
  return errors
}

/**
 * Form state for every form in the portal: values, client checks (shown once a field is left or a
 * submit is tried, then live), server messages per field (cleared when that field changes), the
 * pending state, and focus on the first wrong field after a failed submit (Nielsen 9).
 */
export function useForm<V extends FormValues>({
  initialValues,
  validators,
  onSubmit,
  mapError = defaultMapError,
  idPrefix,
}: UseFormOptions<V>): UseFormResult<V> {
  const generated = useId()
  const prefix = idPrefix ?? `form${generated.replace(/[^a-zA-Z0-9]/g, '')}`
  const [values, setValuesState] = useState<V>(initialValues)
  const [initial, setInitial] = useState<V>(initialValues)
  const [touched, setTouched] = useState<Partial<Record<keyof V, boolean>>>({})
  const [serverErrors, setServerErrors] = useState<FormErrors<V>>({})
  const [formError, setFormError] = useState<UseFormResult<V>['formError']>(null)
  const [submitting, setSubmitting] = useState(false)
  const [submitted, setSubmitted] = useState(false)
  const [focusRequest, setFocusRequest] = useState(0)

  const latest = useRef({ values, validators, onSubmit, mapError, submitting })
  useEffect(() => {
    latest.current = { values, validators, onSubmit, mapError, submitting }
  })

  const clientErrors = useMemo(() => runValidators(values, validators), [values, validators])

  const errors = useMemo(() => {
    const shown: FormErrors<V> = {}
    for (const name of Object.keys(clientErrors) as Array<keyof V>) {
      if (submitted || touched[name]) shown[name] = clientErrors[name]
    }
    for (const name of Object.keys(serverErrors) as Array<keyof V>) {
      shown[name] ??= serverErrors[name]
    }
    return shown
  }, [clientErrors, serverErrors, submitted, touched])

  const idOf = useCallback((name: string) => `${prefix}-${name}`, [prefix])

  // After a failed submit, move focus to the first wrong field in the order the form shows them.
  useEffect(() => {
    if (!focusRequest) return
    const names = Object.keys(latest.current.values)
    const first = names.map((name) => document.getElementById(idOf(name))).find((element) => element?.getAttribute('aria-invalid') === 'true')
    first?.focus()
  }, [focusRequest, idOf])

  const setValues = useCallback((patch: Partial<V>) => {
    setValuesState((current) => ({ ...current, ...patch }))
    setServerErrors((current) => {
      const next = { ...current }
      for (const name of Object.keys(patch)) delete next[name as keyof V]
      return next
    })
    setFormError(null)
  }, [])

  const setValue = useCallback(<K extends keyof V>(name: K, value: V[K]) => setValues({ [name]: value } as unknown as Partial<V>), [setValues])

  const touch = useCallback((name: keyof V) => setTouched((current) => (current[name] ? current : { ...current, [name]: true })), [])

  const input = useCallback(
    (name: keyof V & string): InputBinding => ({
      id: idOf(name),
      name,
      value: String(values[name] ?? ''),
      onChange: (event) => setValue(name, event.target.value as V[typeof name]),
      onBlur: () => touch(name),
    }),
    [idOf, setValue, touch, values],
  )

  const setFailure = useCallback((failure: SubmitFailure) => {
    setServerErrors((failure.fields ?? {}) as FormErrors<V>)
    setFormError(failure.message ?? null)
    if (failure.fields && Object.keys(failure.fields).length > 0) setFocusRequest((count) => count + 1)
  }, [])

  const handleSubmit = useCallback(
    async (event?: { preventDefault: () => void }) => {
      event?.preventDefault()
      const current = latest.current
      if (current.submitting) return
      setSubmitted(true)
      setFormError(null)
      const found = runValidators(current.values, current.validators)
      if (Object.keys(found).length > 0) {
        setFocusRequest((count) => count + 1)
        return
      }
      setSubmitting(true)
      latest.current.submitting = true
      try {
        await current.onSubmit(current.values)
        setServerErrors({})
      } catch (error) {
        setFailure(current.mapError(error))
      } finally {
        setSubmitting(false)
        latest.current.submitting = false
      }
    },
    [setFailure],
  )

  const reset = useCallback((next?: V) => {
    const base = next ?? latest.current.values
    setValuesState(base)
    setInitial(base)
    setTouched({})
    setServerErrors({})
    setFormError(null)
    setSubmitted(false)
  }, [])

  const dirty = useMemo(() => (Object.keys(values) as Array<keyof V>).some((name) => !Object.is(values[name], initial[name])), [initial, values])

  return {
    values,
    errors,
    errorCount: Object.keys(errors).length,
    formError,
    submitting,
    submitted,
    dirty,
    setValue,
    setValues,
    touch,
    input,
    idOf,
    handleSubmit,
    setFailure,
    reset,
  }
}
