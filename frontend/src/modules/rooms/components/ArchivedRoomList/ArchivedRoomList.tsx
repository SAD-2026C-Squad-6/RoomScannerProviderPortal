import { amenityLabels, roomTypeLabels } from '@/config/reference'
import { Button, cardStyles, EmptyState } from '@/ui'
import { cx } from '@/utils/cx'
import { formatDate } from '@/utils/dates'

import { guestsText } from '../../format'
import type { ArchivedRoom, Branch } from '../../types'

export interface ArchivedRoomListProps {
  rooms: readonly ArchivedRoom[]
  branches: readonly Branch[]
  hasMore: boolean
  loadingMore: boolean
  loadMoreFailed: boolean
  onLoadMore: () => void
}

/** Rooms taken off sale, read-only (PP-ROOM-S04). */
export function ArchivedRoomList({ rooms, branches, hasMore, loadingMore, loadMoreFailed, onLoadMore }: ArchivedRoomListProps) {
  if (rooms.length === 0) return <EmptyState title="No archived rooms" description="Rooms you archive show here, with the date they came off sale." />
  const branchOf = (id: string) => branches.find((branch) => branch.id === id)
  return (
    <section aria-label="Archived rooms" className={cx(cardStyles.base, cardStyles.variants.flat, 'overflow-hidden')}>
      <ul className="m-0 list-none p-0">
        {rooms.map((room) => {
          const branch = branchOf(room.branchId)
          return (
            <li key={room.id} className="flex flex-wrap items-start justify-between gap-x-6 gap-y-1 border-b border-dashed border-line px-4 py-4 last:border-b-0 sm:px-6">
              <div className="flex min-w-0 flex-col gap-0.5">
                <h3 className="m-0 font-display text-lg font-bold tracking-title">{room.name}</h3>
                <p className="m-0 text-meta text-ink-3">
                  {branch?.name ?? 'Unknown branch'}, {roomTypeLabels[room.type].toLowerCase()}, {guestsText(room.capacity)}
                </p>
                {room.amenities.length > 0 && <p className="m-0 text-meta text-ink-3">{room.amenities.map((code) => amenityLabels[code]).join(', ')}</p>}
              </div>
              <p className="m-0 text-meta text-ink-3">Archived {formatDate(room.archivedAt, branch?.timeZone)}</p>
            </li>
          )
        })}
      </ul>
      {hasMore && (
        <div className="flex flex-col items-center gap-2 border-t-[1.5px] border-ink p-4">
          {loadMoreFailed && (
            <p role="alert" className="m-0 text-sm text-danger">
              More rooms couldn’t load.
            </p>
          )}
          <Button variant="secondary" onClick={onLoadMore} loading={loadingMore} loadingText="Loading…">
            {loadMoreFailed ? 'Try again' : 'Show more rooms'}
          </Button>
        </div>
      )}
    </section>
  )
}
