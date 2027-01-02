package shrinejar.roomscanner_bookingservice.booking;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;

interface BookingInternalApi {

    /**
     * Books a paid order. The same order again gives the same booking. One that cannot be booked is kept as
     * REJECTED: the guest has paid, so the money goes back and the Customer Portal is told. A request handler has to return
     * its error for it, not throw it, or all of that is undone.
     *
     * @throws shrinejar.roomscanner_bookingservice.partner.PartnerException when the order names no quote of this provider,
     *     or an order ID or payment that belongs to another order
     */
    BookingModel create(short shardId, BookingOrder order);
}
