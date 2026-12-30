import { useRef } from 'react'
import { Link } from 'react-router-dom'

import { amenityLabels, roomStatusDisplay, roomTypeLabels } from '@/config/reference'
import { paths } from '@/config/routes'
import { Badge, Button, cardStyles, EmptyState } from '@/ui'
import { cx } from '@/utils/cx'

import { useArchiveRoom } from '../../hooks'
import { guestsText } from '../../format'
import type { ArchivedRoom, Branch, Room } from '../../types'
import { ArchivePrompt } from '../ArchiveRoom/ArchivePrompt'

export interface RoomListProps {
  rooms: readonly Room[]
  branches: readonly Branch[]
  /** The branch being viewed, for the empty message; null for all branches. */
  branch: Branch | null
  hasMore: boolean
  loadingMore: boolean
  loadMoreFailed: boolean
  onLoadMore: () => void
  /** The just-added room gets a New badge. */
  newRoomId?: string | null
  onArchived: (room: ArchivedRoom) => void
}

interface RoomRowProps {
  room: Room
  branchName: string
  isNew: boolean
  onArchived: (room: ArchivedRoom) => void
}

function RoomRow({ room, branchName, isNew, onArchived }: RoomRowProps) {
  const archive = useArchiveRoom(room.id, { onArchived })
  const trigger = useRef<HTMLButtonElement>(null)
  const status = roomStatusDisplay[room.status]
  const cover = room.photos[0]
  return (
    <li className="border-b border-dashed border-line last:border-b-0">
      <div className="grid grid-cols-[88px_minmax(0,1fr)] items-center gap-4 px-4 py-4 sm:grid-cols-[112px_minmax(0,1fr)_auto_auto] sm:px-6">
        {cover ? (
          <img src={cover.thumbnailUrl} alt="" className="aspect-[4/3] w-full rounded-xl object-cover" />
        ) : room.status !== 'on-sale' ? (
          <span className="flex aspect-[4/3] w-full items-center justify-center rounded-xl bg-sunken text-center text-xs text-ink-3">No photos yet</span>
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
            {isNew && (
              <Badge tone="ink" className="ml-2 align-middle">
                New
              </Badge>
            )}
          </h3>
          <p className="m-0 text-meta text-ink-3">
            {branchName}, {roomTypeLabels[room.type].toLowerCase()}, {guestsText(room.capacity)}
          </p>
          {room.amenities.length > 0 && <p className="m-0 text-meta text-ink-3">{room.amenities.map((code) => amenityLabels[code]).join(', ')}</p>}
          {room.status === 'refused' && room.statusReason && <p className="m-0 text-meta text-danger">{room.statusReason}</p>}
        </div>
        <div className="col-start-2 flex flex-wrap items-center gap-3 sm:col-start-auto sm:contents">
          <Badge tone={status.tone}>{status.label}</Badge>
          {/* Stays while the prompt shows, so "Keep it" can hand focus back to it. */}
          {room.status === 'on-sale' && archive.state !== 'archiving' && archive.state !== 'pending' && (
            <Button ref={trigger} variant="secondary" size="md" aria-label={`Archive ${room.name}`} aria-expanded={archive.state !== 'idle'} onClick={archive.ask}>
              Archive
            </Button>
          )}
        </div>
      </div>
      <ArchivePrompt
        roomName={room.name}
        state={archive.state}
        onArchive={() => void archive.archive()}
        onKeep={() => {
          archive.cancel()
          trigger.current?.focus()
        }}
        className="mx-4 mb-4 sm:mx-6"
      />
    </li>
  )
}

/** Rooms with their cover, branch, bed, guests, amenities and status (PP-ROOM-S03), each with Archive (S04). */
export function RoomList({ rooms, branches, branch, hasMore, loadingMore, loadMoreFailed, onLoadMore, newRoomId, onArchived }: RoomListProps) {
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
        {rooms.map((room) => (
          <RoomRow key={room.id} room={room} branchName={branchName(room.branchId)} isNew={room.id === newRoomId} onArchived={onArchived} />
        ))}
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
