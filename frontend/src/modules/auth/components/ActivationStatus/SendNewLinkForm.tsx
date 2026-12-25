import { Button, TextField } from '@/ui'

import { useSendNewLink } from '../../hooks'

/** Email field and button for a fresh activation link. */
export function SendNewLinkForm() {
  const { form, sentTo } = useSendNewLink()
  if (sentTo)
    return (
      <p role="status" className="m-0 text-body leading-normal">
        We sent a new link to <strong>{sentTo}</strong>. It can take a few minutes; check your spam folder too.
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
