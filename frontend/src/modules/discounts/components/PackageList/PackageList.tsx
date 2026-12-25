import { InlineConfirm, useConfirm } from '@/headless'
import { Button, cardStyles, EmptyState } from '@/ui'
import { cx } from '@/utils/cx'
import { formatDate } from '@/utils/dates'

import { useCancelPackage } from '../../hooks'
import { offText, roomsText } from '../../format'
import type { DiscountPackage } from '../../types'

export interface PackageListProps {
  packages: readonly DiscountPackage[]
  /** The package open in the form, highlighted. */
  editingId?: string | null
  onEdit: (pkg: DiscountPackage) => void
  onCancelled: (pkg: DiscountPackage, roomCount: number) => void
}

// Phones get two columns, so each row reads as a small card (name and discount, then rooms and actions).
const columns = 'grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2 sm:grid-cols-[minmax(0,1fr)_64px_88px_148px] sm:gap-y-3'

function PackageRow({ pkg, editing, onEdit, onCancelled }: { pkg: DiscountPackage; editing: boolean; onEdit: () => void; onCancelled: PackageListProps['onCancelled'] }) {
  const cancel = useCancelPackage()
  const confirm = useConfirm({
    onConfirm: async () => {
      const cancelled = await cancel.run(pkg.id)
      onCancelled(cancelled, pkg.roomCount)
    },
  })
  const effect = pkg.roomCount
    ? `${pkg.roomCount === 1 ? 'The 1 room on it goes' : `The ${pkg.roomCount} rooms on it go`} back to full price. Bookings already made keep their price.`
    : 'No rooms use it.'
  return (
    <li className={cx('border-b border-dashed border-line last:border-b-0', editing && 'bg-sage-50')}>
      <div className={cx(columns, 'px-5 py-3.5 text-sm')}>
        <span className="flex min-w-0 flex-col">
          <span className="font-semibold">{pkg.name}</span>
          <span className="text-meta text-ink-3">Premium members only</span>
        </span>
        <span className="font-display font-bold tabular-nums">{offText(pkg)}</span>
        <span className="text-ink-3">{roomsText(pkg.roomCount)}</span>
        <span className="flex justify-end gap-2">
          <Button size="sm" variant="secondary" aria-label={`Edit ${pkg.name}`} onClick={onEdit}>
            Edit
          </Button>
          {/* Stays while asking, so "Keep it" can hand focus back to it. */}
          <Button size="sm" variant="secondary" aria-label={`Cancel ${pkg.name}`} aria-expanded={confirm.isAsking} onClick={() => confirm.ask()}>
            Cancel
          </Button>
        </span>
      </div>
      <InlineConfirm
        state={confirm}
        className="mx-5 mb-4"
        title={`Cancel ${pkg.name}?`}
        message={effect}
        confirmLabel="Cancel package"
        pendingLabel="Cancelling…"
        error={cancel.error ? `${cancel.error.title}. ${cancel.error.message}` : undefined}
      />
    </li>
  )
}

/** Packages with their discount and rooms; cancelled ones listed below (PP-DISCOUNT-S01). */
export function PackageList({ packages, editingId, onEdit, onCancelled }: PackageListProps) {
  const active = packages.filter((pkg) => pkg.active)
  const cancelled = packages.filter((pkg) => !pkg.active)
  return (
    <section aria-labelledby="packages-title" className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
      <div className="flex items-baseline justify-between gap-4 border-b-[1.5px] border-ink px-5 py-4">
        <h2 id="packages-title" className="m-0 font-display text-xl font-bold tracking-title">
          Packages
        </h2>
        <span className="text-meta text-ink-3">{active.length === 1 ? '1 active' : `${active.length} active`}</span>
      </div>
      {active.length === 0 ? (
        <EmptyState title="No active packages" description="Add one to offer Premium members a lower price." />
      ) : (
        <div>
          <div>
            <div aria-hidden="true" className={cx(columns, 'hidden bg-sunken px-5 py-2.5 text-meta text-ink-3 sm:grid')}>
              <span>Package</span>
              <span>Off</span>
              <span>Rooms</span>
              <span />
            </div>
            <ul aria-label="Active packages" className="m-0 list-none p-0">
              {active.map((pkg) => (
                <PackageRow key={pkg.id} pkg={pkg} editing={pkg.id === editingId} onEdit={() => onEdit(pkg)} onCancelled={onCancelled} />
              ))}
            </ul>
          </div>
        </div>
      )}
      {cancelled.length > 0 && (
        <div className="flex flex-wrap gap-x-4 gap-y-1 border-t-[1.5px] border-ink bg-sunken px-5 py-3 text-meta text-ink-3">
          <span className="font-semibold">Cancelled</span>
          <ul aria-label="Cancelled packages" className="m-0 flex list-none flex-wrap gap-x-4 gap-y-1 p-0">
            {cancelled.map((pkg) => (
              <li key={pkg.id}>
                <span className="line-through">
                  {pkg.name} {offText(pkg)}
                </span>
                {pkg.cancelledAt && `, ${formatDate(pkg.cancelledAt)}`}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}
