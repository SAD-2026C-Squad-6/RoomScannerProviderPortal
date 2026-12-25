import { useId, useMemo } from 'react'

import { branchCountryNames } from '@/config/reference'
import { FormErrorSummary, SearchableSelect, useFocusFirst, type SearchableOption } from '@/headless'
import { Button, cardStyles, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { useAddBranch } from '../../hooks'
import type { Branch, City } from '../../types'

export interface AddBranchFormProps {
  branches: readonly Branch[]
  /** Sub-region cities from reference data: the only cities a branch can be in. */
  cities: readonly City[]
  onAdded: (branch: Branch) => void
  /** Left out when the form can't be closed (the first branch). */
  onClose?: () => void
}

/** Add a branch: a name, a city in the sub-region and a street address (PP-ROOM-S01). */
export function AddBranchForm({ branches, cities, onAdded, onClose }: AddBranchFormProps) {
  // Opened in place from a button: the first field takes focus.
  const panel = useFocusFirst<HTMLFormElement>()
  const form = useAddBranch({ branches, onAdded })
  const titleId = useId()
  const cityOptions = useMemo<SearchableOption<string>[]>(
    () => cities.map((city) => ({ value: city.id, label: city.name, description: branchCountryNames[city.country], keywords: branchCountryNames[city.country] })),
    [cities],
  )

  return (
    <form
      ref={panel}
      noValidate
      aria-labelledby={titleId}
      onSubmit={form.handleSubmit}
      className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'flex flex-wrap gap-6')}
    >
      <div className="flex flex-[1_1_260px] flex-col gap-2.5">
        <h2 id={titleId} className="m-0 font-display text-2xl font-bold tracking-title">
          {branches.length === 0 ? 'Add your first branch' : 'Add another branch'}
        </h2>
        <p className="m-0 text-sm leading-normal text-ink-2">A branch is one address guests travel to. Each branch has its own rooms and photos.</p>
      </div>
      <div className="flex min-w-0 flex-[999_1_460px] flex-col gap-4">
        <FormErrorSummary count={form.submitted ? form.errorCount : 0} goal="save the branch" message={form.formError} />
        <div className="grid gap-3.5 sm:grid-cols-2">
          <TextField label="Branch name" placeholder="Sunrise Da Lat" error={form.errors.name} {...form.input('name')} />
          <SearchableSelect
            label="City"
            id={form.idOf('city')}
            options={cityOptions}
            value={form.values.city}
            onChange={(city) => {
              form.setValue('city', city)
              form.touch('city')
            }}
            placeholder="Type to search"
            emptyText="Branches can be in these cities only."
            error={form.errors.city}
          />
          <TextField className="sm:col-span-2" label="Street address" placeholder="12 Tran Hung Dao, Ward 10" error={form.errors.address} {...form.input('address')} />
        </div>
        <div className="flex flex-wrap gap-2.5 border-t-2 border-dotted border-ink pt-4">
          <Button type="submit" loading={form.submitting} loadingText="Saving…">
            Save branch
          </Button>
          {onClose && (
            <Button variant="secondary" onClick={onClose}>
              Close
            </Button>
          )}
        </div>
      </div>
    </form>
  )
}
