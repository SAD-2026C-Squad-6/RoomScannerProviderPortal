package shrinejar.roomscanner_bookingservice.inventory.dto;

import java.time.LocalDate;
import java.util.UUID;

/** The stay a guest asks a price for. premium is true only when the Customer Portal says the guest is a Premium member. */
public record StayRequest(
    UUID providerId,
    UUID roomId,
    LocalDate checkIn,
    LocalDate checkOut,
    int roomQuantity,
    int adults,
    int children,
    boolean premium) {}
