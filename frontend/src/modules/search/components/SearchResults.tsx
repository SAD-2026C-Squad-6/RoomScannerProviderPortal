import { Link } from 'react-router-dom'

import { amenityLabels, roomTypeLabels } from '@/config/reference'
import { paths } from '@/config/routes'
import { useLoadMoreSentinel } from '@/headless'
import { Avatar, Button, cardStyles, EmptyState, StarIcon } from '@/ui'
import { cx } from '@/utils/cx'
import { formatDate } from '@/utils/dates'
import { formatMoney } from '@/utils/money'

import type { SearchRating, SearchResult, SearchRoomSummary } from '../types'

const COMMENTS_SHOWN = 3

export interface SearchResultsProps {
  /** Null when no room matches. */
  result: SearchResult | null
  hasMore: boolean
  loadingMore: boolean
  loadMoreFailed: boolean
  onLoadMore: () => void
}

function RatingLine({ rating }: { rating: SearchRating }) {
  if (rating === 'unavailable') return <span className="text-meta text-ink-3">Ratings unavailable right now</span>
  if (rating.count === 0 || rating.average === null) return <span className="text-meta text-ink-3">No ratings yet</span>
  return (
    <span className="inline-flex items-center gap-1 text-sm font-semibold">
      <StarIcon size={15} aria-hidden="true" />
      {rating.average.toFixed(1)}
      <span className="font-normal text-ink-3">
        ({rating.count} {rating.count === 1 ? 'rating' : 'ratings'})
      </span>
    </span>
  )
}

/** The newest comments, above the rooms so a long list doesn't hide them. The rest are on the Ratings page. */
function GuestComments({ rating }: { rating: SearchRating }) {
  if (rating === 'unavailable' || rating.comments.length === 0) return null
  return (
    <div className="flex flex-col gap-1.5 border-t border-dashed border-line pt-3">
      <ul aria-label="Newest comments" className="m-0 flex list-none flex-col gap-1.5 p-0">
        {rating.comments.slice(0, COMMENTS_SHOWN).map((comment) => (
          <li key={comment.id} className="text-sm">
            <strong>{comment.stars}/5</strong> {comment.text} <span className="text-ink-3">{formatDate(comment.createdAt)}</span>
          </li>
        ))}
      </ul>
      <Link to={paths.ratings} className="self-start text-sm font-semibold">
        All ratings and comments
      </Link>
    </div>
  )
}

function RoomLine({ room }: { room: SearchRoomSummary }) {
  return (
    <li className="flex flex-wrap items-baseline justify-between gap-x-4 text-sm">
      <span>
        <strong>{room.name}</strong>, {roomTypeLabels[room.type].toLowerCase()}
      </span>
      {room.available === null || !room.pricePerNight ? (
        <span className="text-ink-3">Ask about availability</span>
      ) : (
        <span>
          <span className="text-ink-3">{room.available === 0 ? 'Full' : `${room.available} free`} · </span>
          <strong className="tabular-nums">{formatMoney(room.pricePerNight)}</strong>
          <span className="text-ink-3"> a night</span>
        </span>
      )}
    </li>
  )
}

/** The host as guests see them in search, with the matching rooms (PP-SEARCH-S02); more rooms load on scroll (M02). */
export function SearchResults({ result, hasMore, loadingMore, loadMoreFailed, onLoadMore }: SearchResultsProps) {
  const sentinel = useLoadMoreSentinel({ enabled: hasMore && !loadingMore && !loadMoreFailed, onLoadMore })
  if (!result) return <EmptyState title="No rooms match" description="Try fewer filters, another city or a shorter keyword." />
  return (
    <section aria-label="Search results" className="flex flex-col gap-4">
      <div className={cx(cardStyles.base, cardStyles.variants.flat, cardStyles.padding.md, 'flex flex-col gap-3')}>
        <div className="flex items-start gap-3">
          <Avatar name={result.name} imageUrl={result.logoUrl} size={48} />
          <div className="flex min-w-0 flex-col gap-0.5">
            <h3 className="m-0 font-display text-lg font-bold tracking-title">{result.name}</h3>
            <span className="text-meta text-ink-3">{result.category}</span>
            <RatingLine rating={result.rating} />
          </div>
        </div>
        {result.amenities.length > 0 && <p className="m-0 text-meta text-ink-3">{result.amenities.map((code) => amenityLabels[code]).join(', ')}</p>}
        <GuestComments rating={result.rating} />
        <ul aria-label={`Rooms at ${result.name}`} className="m-0 flex list-none flex-col gap-1.5 border-t border-dashed border-line p-0 pt-3">
          {result.rooms.map((room) => (
            <RoomLine key={room.roomId} room={room} />
          ))}
        </ul>
      </div>
      {hasMore && (
        <div ref={sentinel} className="flex flex-col items-center gap-2">
          {loadMoreFailed && <p className="m-0 text-sm text-danger">More rooms couldn’t load.</p>}
          <Button variant="secondary" onClick={onLoadMore} loading={loadingMore} loadingText="Loading…">
            {loadMoreFailed ? 'Try again' : 'Show more rooms'}
          </Button>
        </div>
      )}
    </section>
  )
}
