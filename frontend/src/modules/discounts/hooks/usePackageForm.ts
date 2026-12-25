import { discountLimits } from '@/config/limits'
import { useForm } from '@/headless'
import { roomsKeys } from '@/modules/rooms'
import { toSubmitFailure } from '@/shared/errors'
import { invalidateQueries } from '@/shared/hooks'

import { PackageConflict } from '../errors'
import { discountService } from '../services'
import type { DiscountPackage } from '../types'
import { discountsKeys } from './keys'

export interface PackageFormValues {
  name: string
  percent: string
}

interface UsePackageFormOptions {
  /** The package being edited; null for a new one. */
  editing: DiscountPackage | null
  /** Active packages, so a repeated name is caught before sending. */
  packages: readonly DiscountPackage[]
  onSaved: (pkg: DiscountPackage, created: boolean) => void
}

const { minPercent, maxPercent, nameMaxLength } = discountLimits

/** New or edited Premium package (PP-DISCOUNT-S01). Edits apply to new quotes only. */
export function usePackageForm({ editing, packages, onSaved }: UsePackageFormOptions) {
  return useForm<PackageFormValues>({
    initialValues: { name: editing?.name ?? '', percent: editing ? String(editing.value) : '' },
    idPrefix: 'package',
    validators: {
      name: (value) => {
        const name = value.trim()
        if (!name) return 'Give the package a name.'
        if (name.length > nameMaxLength) return `Use ${nameMaxLength} characters or fewer.`
        const taken = packages.some((pkg) => pkg.active && pkg.id !== editing?.id && pkg.name.toLowerCase() === name.toLowerCase())
        return taken ? 'A package with this name already exists.' : null
      },
      percent: (value) => {
        const percent = Number(value)
        return value.trim() && Number.isInteger(percent) && percent >= minPercent && percent <= maxPercent ? null : `A whole number from ${minPercent} to ${maxPercent}.`
      },
    },
    onSubmit: async (values) => {
      const draft = { name: values.name.trim(), percent: Number(values.percent) }
      const saved = editing ? await discountService.updatePackage(editing.id, draft, editing.version) : await discountService.createPackage(draft)
      invalidateQueries(discountsKeys.all)
      // Rooms on an edited package show the new discount.
      if (editing) invalidateQueries(roomsKeys.all)
      onSaved(saved, !editing)
    },
    mapError: (error) => {
      if (error instanceof PackageConflict) {
        invalidateQueries(discountsKeys.packages)
        return { fields: {}, message: 'Someone else changed this package while you were editing. Close the form and open it again to see their change.' }
      }
      return toSubmitFailure(error, { subject: 'package' })
    },
  })
}
