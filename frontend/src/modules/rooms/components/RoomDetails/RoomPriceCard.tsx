import { Card } from '@/ui'
import { formatMoney } from '@/utils/money'

import type { RoomDetails } from '../../types'

export interface RoomPriceCardProps {
  room: RoomDetails
}

const unitsText = (units: number) => (units === 1 ? '1 unit' : `${units} units`)

/**
 * What guests pay a night, with the discount package on the room. Booking owns price, units and
 * discount; this is its last reported copy, so it may lag a moment behind.
 */
export function RoomPriceCard({ room }: RoomPriceCardProps) {
  const { sellable } = room
  let body
  if (sellable) {
    const { pricePerNight: price, discount } = sellable
    let guestAmount = price.amount
    if (discount?.type === 'percent') guestAmount = Math.round((price.amount * (100 - discount.value)) / 100)
    else if (discount && discount.currency === price.currency) guestAmount = Math.max(0, price.amount - discount.value)
    const discountText = discount
      ? `${discount.name} ${discount.type === 'percent' ? `−${discount.value}%` : `−${formatMoney({ amount: discount.value, currency: discount.currency ?? price.currency })}`} is on.`
      : 'No discount on this room.'
    body = (
      <>
        <p className="m-0 flex flex-wrap items-baseline gap-2">
          <span className="font-display text-[34px] leading-none font-extrabold tabular-nums">{formatMoney({ amount: guestAmount, currency: price.currency })}</span>
          {guestAmount !== price.amount && (
            <span className="text-sm text-ink-3 line-through">
              <span className="sr-only">Full price </span>
              {formatMoney(price)}
            </span>
          )}
        </p>
        <p className="m-0 text-sm text-ink-2">{discountText}</p>
        <p className="m-0 text-sm text-ink-2">{unitsText(sellable.units)} of this room.</p>
        <p className="m-0 text-meta text-ink-3">Booking and payment keep the price and units; they can’t be changed here.</p>
      </>
    )
  } else if (room.sellableUnavailable) {
    body = <p className="m-0 text-sm text-ink-2">The price and units can’t be shown right now. Booking and payment isn’t answering; try again in a few minutes.</p>
  } else {
    body = <p className="m-0 text-sm text-ink-2">The price and units show here once the room is on sale.</p>
  }
  return (
    <Card as="section" variant="raised" padding="lg" aria-labelledby="room-price-title" className="flex flex-col gap-2.5">
      <h2 id="room-price-title" className="m-0 text-sm font-semibold">
        What guests pay a night
      </h2>
      {body}
    </Card>
  )
}
