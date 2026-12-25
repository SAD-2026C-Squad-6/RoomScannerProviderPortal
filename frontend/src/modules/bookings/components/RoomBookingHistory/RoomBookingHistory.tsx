import { paths } from '@/config/routes'
import { cardStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { useRoomBookings } from '../../hooks'
import { BookingList } from '../BookingList'

/** A room's bookings on its page: the same BookingList, compact and read-only (ARCH-D03). */
export function RoomBookingHistory({ roomId }: { roomId: string }) {
  const list = useRoomBookings(roomId)
  return (
    <section aria-labelledby="room-bookings" className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
      <h2 id="room-bookings" className="m-0 border-b-[1.5px] border-ink px-5 py-4 font-display text-lg font-bold tracking-title">
        Bookings for this room
      </h2>
      <BookingList
        list={list}
        variant="compact"
        label="Bookings for this room"
        hrefFor={(booking) => paths.booking(booking.ref)}
        empty={<p className="m-0 px-5 py-4 text-sm text-ink-3">No bookings yet. They show here once guests book this room.</p>}
      />
    </section>
  )
}
