import { useId, type FormEvent } from 'react'

import { findCountry } from '@/config/countries'
import { ChipSingleSelect, FormErrorSummary, InlineConfirm, useConfirm } from '@/headless'
import { BusinessDetailsFields, countryPatch } from '@/modules/auth'
import { Badge, Button, cardStyles, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { useProfileForm } from '../../hooks'
import type { Profile, ProviderCategory } from '../../types'

export interface ProfileFormProps {
  profile: Profile
  /** A new save is tried: the page takes down the last "Saved". */
  onSubmit: () => void
  /** What Account stored; the page shows it (PP-PROFILE-U01). */
  onSaved: (profile: Profile) => void
  /** Someone saved the profile elsewhere: offer a reload. */
  onConflict: () => void
}

const categories: { value: ProviderCategory; label: string }[] = [
  { value: 'Homestay', label: 'Homestay' },
  { value: 'Hotel', label: 'Hotel' },
  { value: 'Resort', label: 'Resort' },
  { value: 'Motel/Hostel', label: 'Motel or hostel' },
]

/**
 * Business details (design "Your business"; PP-PROFILE-S01): type of place, name, country, phone
 * and address. The sign-in email is shown, not edited. A new country asks first, because Account
 * moves the record (U02).
 */
export function ProfileForm({ profile, onSubmit, onSaved, onConflict }: ProfileFormProps) {
  const titleId = useId()
  const form = useProfileForm({ profile, onSaved, onConflict })
  const countryChanged = form.values.country !== profile.country
  const moveConfirm = useConfirm({ onConfirm: () => form.handleSubmit() })

  const submit = (event: FormEvent) => {
    event.preventDefault()
    onSubmit()
    if (countryChanged) moveConfirm.ask()
    else void form.handleSubmit()
  }

  return (
    <form noValidate aria-labelledby={titleId} onSubmit={submit} className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'flex flex-col gap-5')}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id={titleId} className="m-0 font-display text-2xl font-bold tracking-title">
          Business details
        </h2>
        {profile.signInMethod === 'google' && <Badge tone="outline">Signed in with Google</Badge>}
      </div>
      <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="save your details" message={form.formError} />
      <ChipSingleSelect
        legend="Type of place"
        options={categories}
        value={form.values.category}
        onChange={(category) => {
          form.setValue('category', category)
          form.touch('category')
        }}
        error={form.errors.category}
      />
      <BusinessDetailsFields form={form} setCountry={(country) => form.setValues(countryPatch(form.values, country))} />
      <TextField label="Sign-in email" type="email" value={profile.email} readOnly hint="This is how you sign in, so it can’t be changed here." />
      <InlineConfirm
        state={moveConfirm}
        layout="stack"
        title={`Move your account to ${findCountry(form.values.country)?.name ?? 'the new country'}?`}
        message="Changing your country of residence moves your account record. You’ll stay signed in."
        confirmLabel="Save and move"
        pendingLabel="Saving…"
      />
      {/* Stays while the country question shows, so "Keep it" can hand focus back to Save. */}
      <div className="flex flex-wrap items-center gap-3 border-t-2 border-dotted border-ink pt-4">
        <Button type="submit" loading={form.submitting} loadingText="Saving…">
          Save changes
        </Button>
      </div>
    </form>
  )
}
