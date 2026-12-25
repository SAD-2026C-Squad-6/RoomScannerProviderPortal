import type { ReactNode } from 'react'

import type { Room } from '../hooks'
import { RoomCard } from './RoomCard'
import { ErrorNotice } from './RoomSection'
import { button, skeleton } from './rooms.styles'

interface RoomListProps {
  rooms: Room[]
  status: 'loading' | 'success' | 'error'
  error: string | null
  onRetry: () => void
  hasMore: boolean
  loadingMore: boolean
  loadMoreError: string | null
  onLoadMore: () => void
  /** Branch names by ID, to show where each room is. */
  branchNames?: Readonly<Record<string, string>>
  /** Where a room's page is. With it, each room name links there. */
  roomHref?: (roomId: string) => string
  onSelectRoom?: (roomId: string) => void
  /** Shown when there are no rooms, e.g. a hint about what to do next. */
  empty: ReactNode
}

const SKELETON_COUNT = 4

const card = 'card overflow-hidden'
const headerRow = 'hidden gap-4 border-b-[1.5px] border-ink bg-paper px-6 py-3 text-meta text-ink-3 md:grid md:grid-cols-[112px_minmax(0,1.6fr)_120px_150px]'
const rowDivider = 'border-b border-dashed border-line last:border-b-0'

/** The provider's rooms as rows in one card, with loading, empty, error and "Load more" states. */
export function RoomList({
  rooms,
  status,
  error,
  onRetry,
  hasMore,
  loadingMore,
  loadMoreError,
  onLoadMore,
  branchNames = {},
  roomHref,
  onSelectRoom,
  empty,
}: RoomListProps) {
  if (status === 'error') return <ErrorNotice message={error ?? 'Rooms can’t load right now. Try again.'} onRetry={onRetry} />

  const header = (
    <div className={headerRow} aria-hidden="true">
      <span />
      <span>Room</span>
      <span>Photos</span>
      <span>Status</span>
    </div>
  )

  if (status === 'loading') {
    return (
      <section className={card} aria-label="Room list">
        {header}
        <ul className="m-0 list-none p-0" aria-busy="true" aria-label="Loading rooms">
          {Array.from({ length: SKELETON_COUNT }, (_, i) => (
            <li key={i} className={`${rowDivider} flex items-center gap-4 px-4 py-4 sm:px-6`} data-testid="room-skeleton">
              <span className={`${skeleton.block} aspect-[4/3] w-[88px] shrink-0 sm:w-28`} />
              <span className="flex flex-1 flex-col gap-2">
                <span className={`${skeleton.block} h-5 w-1/2`} />
                <span className={`${skeleton.block} h-3.5 w-1/3`} />
              </span>
            </li>
          ))}
        </ul>
      </section>
    )
  }

  if (rooms.length === 0) {
    return (
      <section className={card} aria-label="Room list">
        <p className="m-0 px-6 py-10 text-center text-body text-ink-2">{empty}</p>
      </section>
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <section className={card} aria-label="Room list">
        {header}
        <ul className="m-0 list-none p-0" aria-label="Rooms">
          {rooms.map((room) => (
            <li key={room.id} className={rowDivider}>
              <RoomCard room={room} branchName={branchNames[room.branchId] ?? null} href={roomHref?.(room.id)} onSelect={onSelectRoom} />
            </li>
          ))}
        </ul>
      </section>
      {loadMoreError && <ErrorNotice message={loadMoreError} onRetry={onLoadMore} />}
      {hasMore && !loadMoreError && (
        <button type="button" className={`${button.secondary} self-center`} onClick={onLoadMore} disabled={loadingMore} aria-busy={loadingMore}>
          {loadingMore ? 'Loading…' : 'Load more rooms'}
        </button>
      )}
    </div>
  )
}
