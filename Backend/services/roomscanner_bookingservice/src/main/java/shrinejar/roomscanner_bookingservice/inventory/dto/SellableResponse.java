package shrinejar.roomscanner_bookingservice.inventory.dto;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.dto.Money;

public record SellableResponse(
    UUID roomId,
    Money pricePerNight,
    int baseQuantity) {}
