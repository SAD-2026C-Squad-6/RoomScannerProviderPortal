import { Link } from 'react-router-dom'

import { amenityLabels, roomStatusDisplay, roomTypeLabels } from '@/config/reference'
import { paths } from '@/config/routes'
import { Badge, Button, cardStyles, EmptyState } from '@/ui'
import { cx } from '@/utils/cx'

import { guestsText } from '../../format'
import type { Branch, Room } from '../../types'

export interface RoomListProps {
  rooms: readonly Room[]
  branches: readonly Branch[]
  /** The branch being viewed, for the empty message; null for all branches. */
  branch: Branch | null
  hasMore: boolean
  loadingMore: boolean
  onLoadMore: () => void
  /** The just-added room gets a New badge. */
  newRoomId?: string | null
}

/** Rooms with their cover, branch, bed, guests, amenities and status (PP-ROOM-S03). */
export function RoomList({ rooms, branches, branch, hasMore, loadingMore, onLoadMore, newRoomId }: RoomListProps) {
  if (rooms.length === 0)
    return (
      <EmptyState
        title={branch ? `No rooms at ${branch.name} yet` : 'No rooms yet'}
        description={branch ? 'Add one so guests can book this branch.' : 'Add a room so guests can book your branches.'}
      />
    )

  const branchName = (id: string) => branches.find((entry) => entry.id === id)?.name ?? 'Unknown branch'
  return (
    <section aria-label="Room list" className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
      <ul className="m-0 list-none p-0">
        {rooms.map((room) => {
          const status = roomStatusDisplay[room.status]
          const cover = room.photos[0]
          return (
            <li key={room.id} className="grid grid-cols-[88px_minmax(0,1fr)] items-center gap-4 border-b border-dashed border-line px-4 py-4 last:border-b-0 sm:grid-cols-[112px_minmax(0,1fr)_auto] sm:px-6">
              {cover ? (
                <img src={cover.thumbnailUrl} alt="" className="aspect-[4/3] w-full rounded-xl object-cover" />
              ) : (
                <Link
                  to={paths.room(room.id)}
                  className="flex aspect-[4/3] w-full items-center justify-center rounded-xl border-[1.5px] border-dashed border-ink bg-sunken text-center text-xs font-semibold text-ink no-underline"
                  aria-label={`Add photos to ${room.name}`}
                >
                  Add photos
                </Link>
              )}
              <div className="flex min-w-0 flex-col gap-0.5">
                <h3 className="m-0 font-display text-lg font-bold tracking-title">
                  <Link to={paths.room(room.id)} className="text-ink">
                    {room.name}
                  </Link>
                  {room.id === newRoomId && (
                    <Badge tone="ink" className="ml-2 align-middle">
                      New
                    </Badge>
                  )}
                </h3>
                <p className="m-0 text-meta text-ink-3">
                  {branchName(room.branchId)}, {roomTypeLabels[room.type].toLowerCase()}, {guestsText(room.capacity)}
                </p>
                {room.amenities.length > 0 && <p className="m-0 text-meta text-ink-3">{room.amenities.map((code) => amenityLabels[code]).join(', ')}</p>}
                {room.status === 'refused' && room.statusReason && <p className="m-0 text-meta text-danger">{room.statusReason}</p>}
              </div>
              <div className="col-start-2 sm:col-start-3">
                <Badge tone={status.tone}>{status.label}</Badge>
              </div>
            </li>
          )
        })}
      </ul>
      {hasMore && (
        <div className="flex justify-center border-t-[1.5px] border-ink p-4">
          <Button variant="secondary" onClick={onLoadMore} loading={loadingMore} loadingText="Loading…">
            Show more rooms
          </Button>
        </div>
      )}
    </section>
  )
}
