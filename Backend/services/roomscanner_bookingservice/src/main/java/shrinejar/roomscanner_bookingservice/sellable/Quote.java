package shrinejar.roomscanner_bookingservice.sellable;

import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;

/** What a stay costs: nights × nightly rate × units, less the room's running discount. */
public record Quote(Money nightlyRate, String discountName, long discountAmount, Money total) {}
