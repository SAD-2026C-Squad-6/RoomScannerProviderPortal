import { useMemo } from 'react'

import { Select, type SelectOption } from '@/headless'
import { formatMoney } from '@/utils/money'

import { discountedPrice, packageLabel } from '../../format'
import type { DiscountPackage, Money } from '../../types'

export interface PackagePickerProps {
  label: string
  /** Active packages to choose from. */
  packages: readonly DiscountPackage[]
  value: string | null
  onChange: (packageId: string | null) => void
  /** The room's full price: each choice shows what a Premium guest would pay. */
  price?: Money
  hideLabel?: boolean
  disabled?: boolean
}

const NONE = 'none'

/** One package per room, or none (design "Discounts" and "Room details"). */
export function PackagePicker({ label, packages, value, onChange, price, hideLabel, disabled }: PackagePickerProps) {
  const options = useMemo<SelectOption<string>[]>(
    () => [
      { value: NONE, label: 'No discount', description: price ? formatMoney(price) : undefined },
      ...packages.map((pkg) => ({ value: pkg.id, label: packageLabel(pkg), description: price ? formatMoney(discountedPrice(price, pkg)) : undefined })),
    ],
    [packages, price],
  )
  return (
    <Select
      label={label}
      hideLabel={hideLabel}
      options={options}
      value={value ?? NONE}
      onChange={(next) => onChange(next === NONE ? null : next)}
      disabled={disabled}
      placeholder="No discount"
    />
  )
}
