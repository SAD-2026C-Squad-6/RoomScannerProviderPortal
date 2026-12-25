import { useId } from 'react'

import { discountLimits } from '@/config/limits'
import { FormErrorSummary, useFocusFirst } from '@/headless'
import { Button, cardStyles, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { usePackageForm } from '../../hooks'
import type { DiscountPackage } from '../../types'

export interface PackageFormProps {
  editing: DiscountPackage | null
  packages: readonly DiscountPackage[]
  onSaved: (pkg: DiscountPackage, created: boolean) => void
  onClose: () => void
}

/** New or edited package (design "Discounts"): a name and a percent off, for Premium members only. */
export function PackageForm({ editing, packages, onSaved, onClose }: PackageFormProps) {
  // Opened in place from a button: the first field takes focus.
  const panel = useFocusFirst<HTMLFormElement>()
  const form = usePackageForm({ editing, packages, onSaved })
  const titleId = useId()
  return (
    <form
      ref={panel}
      noValidate
      aria-labelledby={titleId}
      onSubmit={form.handleSubmit}
      className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'flex flex-col gap-5')}
    >
      <h2 id={titleId} className="m-0 font-display text-2xl font-bold tracking-title">
        {editing ? `Edit ${editing.name}` : 'New package'}
      </h2>
      <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="save the package" message={form.formError} />
      <div className="grid gap-3.5 sm:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <TextField label="Name" placeholder="Tet Holiday" maxLength={discountLimits.nameMaxLength} error={form.errors.name} {...form.input('name')} />
        <TextField
          label="Percent off"
          type="number"
          inputMode="numeric"
          min={discountLimits.minPercent}
          max={discountLimits.maxPercent}
          placeholder="12"
          error={form.errors.percent}
          {...form.input('percent')}
        />
      </div>
      <p className="m-0 text-sm">
        <span className="text-ink-3">Who gets it: </span>
        <strong>Premium members only</strong>, until you cancel the package.
      </p>
      <div className="flex flex-wrap items-center gap-2.5 border-t-2 border-dotted border-ink pt-4">
        <Button type="submit" loading={form.submitting} loadingText="Saving…">
          {editing ? 'Save changes' : 'Add package'}
        </Button>
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
        <span className="text-meta text-ink-3">Bookings already made keep the price they were made at.</span>
      </div>
    </form>
  )
}
