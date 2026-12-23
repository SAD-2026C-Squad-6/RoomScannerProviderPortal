import { cardStyles, EmptyState } from '@/ui'
import { cx } from '@/utils/cx'
import { formatMoney } from '@/utils/money'

import { useAssignPackage } from '../../hooks'
import { discountedPrice } from '../../format'
import type { DiscountPackage, RoomPolicy } from '../../types'
import { PackagePicker } from './PackagePicker'

export interface RoomPolicyListProps {
  rooms: readonly RoomPolicy[]
  packages: readonly DiscountPackage[]
  onAssigned: (room: RoomPolicy, pkg: DiscountPackage | null) => void
}

// Phones get two columns: room and full price, then the picker and what guests pay on full rows.
const columns = 'grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2 md:grid-cols-[minmax(0,1.2fr)_80px_minmax(200px,1fr)_120px] md:gap-y-3'

function RoomRow({ room, packages, onAssigned }: { room: RoomPolicy; packages: readonly DiscountPackage[]; onAssigned: RoomPolicyListProps['onAssigned'] }) {
  const assign = useAssignPackage(room.roomId)
  const current = packages.find((pkg) => pkg.id === room.packageId) ?? null
  const guestPays = discountedPrice(room.price, current)
  // Not disabled while saving: that would drop keyboard focus. A second pick waits (mutate ignores it).
  const pick = async (packageId: string | null) => {
    if (packageId === room.packageId || assign.pending) return
    const outcome = await assign.mutate(packageId)
    if (outcome.ok) onAssigned(room, packages.find((pkg) => pkg.id === packageId) ?? null)
  }
  const problem = assign.error ? (assign.error.fields.package ?? `${assign.error.title}. ${assign.error.message}`) : null
  return (
    <li className="border-b border-dashed border-line last:border-b-0">
      <div className={cx(columns, 'px-5 py-3 text-sm')}>
        <span className="flex min-w-0 flex-col">
          <span className="font-semibold">{room.roomName}</span>
          <span className="text-meta text-ink-3">{room.branchName}</span>
        </span>
        <span className="flex flex-col text-right tabular-nums">
          <span className="text-meta text-ink-3 md:hidden">Full price</span>
          {formatMoney(room.price)}
        </span>
        <div className="col-span-2 md:col-span-1">
          <PackagePicker label={`Package for ${room.roomName}`} hideLabel packages={packages} value={room.packageId} onChange={(id) => void pick(id)} price={room.price} />
        </div>
        <span className="col-span-2 flex items-baseline justify-between gap-2 md:col-span-1 md:flex-col md:items-end md:justify-start">
          <span className="text-meta text-ink-3 md:hidden">Guest pays a night</span>
          <span className="flex flex-col items-end">
            <strong className="font-display tabular-nums">{formatMoney(guestPays)}</strong>
            {current && <span className="text-meta text-ink-3">Premium members</span>}
          </span>
        </span>
      </div>
      {problem && (
        <p role="alert" className="m-0 px-5 pb-3 text-sm text-danger">
          {problem}
        </p>
      )}
    </li>
  )
}

/** "Rooms on a package": one package per room, replacing the current one (PP-DISCOUNT-S01). */
export function RoomPolicyList({ rooms, packages, onAssigned }: RoomPolicyListProps) {
  const active = packages.filter((pkg) => pkg.active)
  const onPackage = rooms.filter((room) => room.packageId).length
  return (
    <section aria-labelledby="room-policies-title" className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
      <div className="flex items-baseline justify-between gap-4 border-b-[1.5px] border-ink px-5 py-4">
        <h2 id="room-policies-title" className="m-0 font-display text-xl font-bold tracking-title">
          Rooms on a package
        </h2>
        <span className="text-meta text-ink-3">
          {onPackage} of {rooms.length} rooms
        </span>
      </div>
      {rooms.length === 0 ? (
        <EmptyState title="No rooms on sale yet" description="Rooms show here once guests can book them." />
      ) : (
        <div>
          <div>
            <div aria-hidden="true" className={cx(columns, 'hidden bg-sunken px-5 py-2.5 text-meta text-ink-3 md:grid')}>
              <span>Room</span>
              <span className="text-right">Full price</span>
              <span>Package</span>
              <span className="text-right">Guest pays a night</span>
            </div>
            <ul aria-label="Rooms and their packages" className="m-0 list-none p-0">
              {rooms.map((room) => (
                <RoomRow key={room.roomId} room={room} packages={active} onAssigned={onAssigned} />
              ))}
            </ul>
          </div>
        </div>
      )}
    </section>
  )
}
