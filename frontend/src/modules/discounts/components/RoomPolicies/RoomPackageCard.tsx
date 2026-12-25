import { useState } from 'react'
import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { cardStyles, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'

import { useAssignPackage, useDiscountPackages } from '../../hooks'
import { packageLabel } from '../../format'
import type { Money } from '../../types'
import { PackagePicker } from './PackagePicker'

export interface RoomPackageCardProps {
  roomId: string
  roomName: string
  /** The package on the room now, from the room's sellable copy. */
  packageId: string | null
  price?: Money
}

/** The room page's "Discount package" select: one package per room (design "Room details"). */
export function RoomPackageCard({ roomId, roomName, packageId, price }: RoomPackageCardProps) {
  const packages = useDiscountPackages()
  const assign = useAssignPackage(roomId)
  const [note, setNote] = useState<string | null>(null)
  const active = (packages.data ?? []).filter((pkg) => pkg.active)

  const pick = async (next: string | null) => {
    if (next === packageId) return
    setNote(null)
    const outcome = await assign.mutate(next)
    if (!outcome.ok) return
    const pkg = active.find((entry) => entry.id === next)
    setNote(pkg ? `${roomName} is on ${packageLabel(pkg)} for Premium members.` : `${roomName} is back to full price.`)
  }

  return (
    <section aria-labelledby="room-package-title" className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.md, 'flex flex-col gap-3')}>
      <h2 id="room-package-title" className="m-0 font-display text-lg font-bold tracking-title">
        Discount for Premium members
      </h2>
      {packages.status === 'error' ? (
        <StatusLine tone="error">Packages couldn’t be loaded. Reload the page to try again.</StatusLine>
      ) : (
        <PackagePicker label="Discount package" packages={active} value={packageId} onChange={(next) => void pick(next)} price={price} disabled={packages.status === 'loading' || assign.pending} />
      )}
      <span className="text-meta text-ink-3">
        One package per room. Make new ones on <Link to={paths.discounts}>Discounts</Link>.
      </span>
      {assign.error && <StatusLine tone="error">{assign.error.fields.package ?? `${assign.error.title}. ${assign.error.message}`}</StatusLine>}
      {note && !assign.error && <StatusLine>{note}</StatusLine>}
    </section>
  )
}
