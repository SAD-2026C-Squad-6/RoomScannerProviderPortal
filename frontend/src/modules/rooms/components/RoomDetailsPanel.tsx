import { formatMoney } from '@/utils/money'

import { useRoomDetails, type Room } from '../hooks'
import { AmenityChips } from './AmenityChips'
import { AvailabilityCalendar } from './AvailabilityCalendar'
import { inAppClick } from './navigation'
import { RoomCard } from './RoomCard'
import { RoomGallery } from './RoomGallery'
import { ErrorNotice } from './RoomSection'
import { button, skeleton, surface, text } from './rooms.styles'

interface RoomDetailsPanelProps {
  roomId: string
  /** Branch names by ID, for the subtitle. */
  branchNames?: Readonly<Record<string, string>>
  /** URL of the rooms list, for "All rooms". */
  listHref: string
  /** Back to the list, in-app. */
  onBack: () => void
}

function BackLink({ href, onBack, label = 'All rooms' }: { href: string; onBack: () => void; label?: string }) {
  return (
    <a href={href} className={button.link} onClick={inAppClick(onBack)}>
      <svg className="size-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <path d="M15 6l-6 6 6 6" />
      </svg>
      {label}
    </a>
  )
}

/** What guests pay and how many of the room there are: Booking's sellable snapshot (read-only here). */
function PriceCard({ room }: { room: Room }) {
  const sellable = room.sellable
  return (
    <section aria-labelledby="room-price" className={surface.aside}>
      <h2 id="room-price" className={text.label}>
        What guests pay a night
      </h2>
      {sellable?.pricePerNight ? (
        <span className="font-display text-[44px] leading-none font-extrabold tracking-[-0.04em] tabular-nums" data-testid="room-price">
          {formatMoney(sellable.pricePerNight)}
        </span>
      ) : (
        <span className="font-display text-2xl font-bold">Not set</span>
      )}
      <dl className="m-0 flex items-baseline gap-2 text-sm">
        <dt className="text-ink-2">Rooms of this type</dt>
        <dd className="m-0 font-semibold">{sellable?.baseQuantity ?? 'Not set'}</dd>
      </dl>
      {!sellable && <p className={`m-0 ${text.muted}`}>Price and quantity can’t load right now. They are managed with bookings.</p>}
    </section>
  )
}

/** The room's own page (design: Room details): header, photos, amenities, availability, price. */
export function RoomDetailsPanel({ roomId, branchNames = {}, listHref, onBack }: RoomDetailsPanelProps) {
  const details = useRoomDetails(roomId)
  const { applyChange } = details
  const handleChange = (change: Partial<Room>) => void applyChange(change)

  if (details.status === 'loading' || details.status === 'idle') {
    return (
      <div className="flex flex-col gap-7" aria-busy="true" aria-label="Loading room">
        <BackLink href={listHref} onBack={onBack} />
        <span className={`${skeleton.block} h-14 w-2/3 sm:w-1/2`} />
        <span className={`${skeleton.block} h-4 w-1/3`} />
        <div className="grid grid-cols-2 gap-2.5 lg:grid-cols-4">
          <span className={`${skeleton.block} col-span-2 row-span-2 aspect-[4/3] rounded-card`} />
          <span className={`${skeleton.block} aspect-[4/3] rounded-2xl`} />
          <span className={`${skeleton.block} aspect-[4/3] rounded-2xl`} />
        </div>
      </div>
    )
  }

  if (details.notFound) {
    return (
      <div className="flex flex-col gap-6 py-6" role="alert">
        <h1 className={text.pageTitle}>This room isn’t in your catalogue</h1>
        <p className={`m-0 max-w-xl ${text.body}`}>The link may be wrong, or the room belongs to another account.</p>
        <a href={listHref} className={`${button.primary} self-start no-underline hover:text-white`} onClick={inAppClick(onBack)}>
          Back to Rooms
        </a>
      </div>
    )
  }

  if (details.status === 'error' || !details.room) {
    return (
      <div className="flex flex-col gap-6">
        <BackLink href={listHref} onBack={onBack} />
        <ErrorNotice message={details.error ?? 'Something went wrong on our side. Try again.'} onRetry={details.reload} />
      </div>
    )
  }

  const room = details.room
  return (
    <div className="flex flex-col gap-7" aria-busy={details.isRefreshing}>
      <div className="flex flex-col gap-3">
        <BackLink href={listHref} onBack={onBack} />
        <RoomCard room={room} layout="summary" headingLevel={1} branchName={branchNames[room.branchId] ?? null} />
      </div>

      <RoomGallery room={room} onChange={handleChange} onReload={details.reload} />

      <div className="flex flex-wrap items-start gap-7">
        <div className="flex min-w-0 flex-[999_1_560px] flex-col gap-7">
          <AmenityChips room={room} onSaved={handleChange} onReload={details.reload} />
          <AvailabilityCalendar roomId={room.id} roomName={room.name} />
        </div>
        <aside className="flex min-w-0 flex-[1_1_300px] flex-col gap-5" aria-label="Price and quantity">
          <PriceCard room={room} />
        </aside>
      </div>
    </div>
  )
}
