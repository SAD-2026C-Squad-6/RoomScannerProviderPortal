package shrinejar.roomscanner_bookingservice.booking;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;

interface BookingInternalApi {

    /**
     * Books a paid order. One that cannot be booked is kept as REJECTED, because the guest has paid and must get the
     * money back.
     *
     * @throws shrinejar.roomscanner_bookingservice.partner.PartnerException when the order names no quote of this provider
     */
    BookingModel create(short shardId, BookingOrder order);
}
