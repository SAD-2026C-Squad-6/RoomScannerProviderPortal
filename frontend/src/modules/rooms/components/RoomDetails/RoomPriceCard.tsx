import { Button, Card } from '@/ui'
import { formatMoney } from '@/utils/money'

import { useRoomPrice } from '../../hooks'
import type { RoomDetails, RoomStatus, Sellable } from '../../types'

export interface RoomPriceCardProps {
  room: RoomDetails
  /** The price, when it was missing and could be read after all. */
  onFound: (sellable: Sellable) => void
}

const unitsText = (units: number) => (units === 1 ? '1 unit' : `${units} units`)

const noPriceText: Record<RoomStatus, string> = {
  'setting-up': 'The price and units show here once the room is on sale.',
  'on-sale': 'The price and units can’t be shown right now. The room is still on sale.',
  refused: 'There is no price to show, because this room isn’t on sale.',
  archiving: 'There is no price to show, because this room is being archived.',
}

/** The full price, and what Premium members pay with the package on the room (PP-DISCOUNT-S01). */
function Price({ sellable: { pricePerNight: price, units, discount } }: { sellable: Sellable }) {
  let off = 0
  if (discount?.type === 'percent') off = Math.round((price.amount * discount.value) / 100)
  else if (discount && discount.currency === price.currency) off = Math.min(discount.value, price.amount)
  return (
    <>
      <p className="m-0 font-display text-[34px] leading-none font-extrabold tabular-nums">{formatMoney(price)}</p>
      <p className="m-0 text-sm text-ink-2">
        {discount ? (
          <>
            Premium members pay <strong className="tabular-nums">{formatMoney({ ...price, amount: price.amount - off })}</strong> with {discount.name}.
          </>
        ) : (
          'No discount on this room.'
        )}
      </p>
      <p className="m-0 text-sm text-ink-2">{unitsText(units)} of this room.</p>
      <p className="m-0 text-meta text-ink-3">Booking and payment keep the price and units; they can’t be changed here.</p>
    </>
  )
}

/** Why there is no price. A room on sale should have one, so the host can ask for it again. */
function NoPrice({ room: { id, status }, onFound }: RoomPriceCardProps) {
  const price = useRoomPrice(id, { onFound })
  return (
    <>
      <p role="status" className="m-0 text-sm text-ink-2">
        {status === 'on-sale' && price.state === 'still-missing' ? 'The price and units still can’t be shown. Try again in a few minutes.' : noPriceText[status]}
      </p>
      {status === 'on-sale' && (
        <Button variant="secondary" size="md" className="self-start" loading={price.state === 'checking'} loadingText="Checking…" onClick={() => void price.refresh()}>
          Try again
        </Button>
      )}
    </>
  )
}

/**
 * What guests pay a night. Booking owns price, units and discount; this is its last reported
 * copy, so it may lag a moment behind.
 */
export function RoomPriceCard({ room, onFound }: RoomPriceCardProps) {
  return (
    <Card as="section" variant="raised" padding="lg" aria-labelledby="room-price-title" className="flex flex-col gap-2.5">
      <h2 id="room-price-title" className="m-0 text-sm font-semibold">
        What guests pay a night
      </h2>
      {room.sellable ? <Price sellable={room.sellable} /> : <NoPrice room={room} onFound={onFound} />}
    </Card>
  )
}
