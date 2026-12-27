import { useEffect, useRef } from 'react'

import { Button, TextField } from '@/ui'

import { useSendNewLink } from '../../hooks'

/** Email field and button for a fresh activation link. */
export function SendNewLinkForm() {
  const { form, sentTo } = useSendNewLink()
  const sent = useRef<HTMLParagraphElement>(null)
  // The form the host was using goes away: put focus on what replaced it, which reads it out.
  useEffect(() => {
    if (sentTo) sent.current?.focus()
  }, [sentTo])
  if (sentTo)
    return (
      <p ref={sent} tabIndex={-1} role="status" className="m-0 text-body leading-normal outline-none">
        If <strong>{sentTo}</strong> has an account waiting to be confirmed, a new link is on its way. It can take a few minutes; check your spam folder too.
      </p>
    )
  return (
    <form noValidate onSubmit={form.handleSubmit} className="flex flex-col gap-3">
      <TextField
        label="Email you signed up with"
        type="email"
        autoComplete="email"
        error={form.errors.email ?? (form.formError || undefined)}
        {...form.input('email')}
      />
      <Button type="submit" loading={form.submitting} loadingText="Sending…">
        Send a new link
      </Button>
    </form>
  )
}
