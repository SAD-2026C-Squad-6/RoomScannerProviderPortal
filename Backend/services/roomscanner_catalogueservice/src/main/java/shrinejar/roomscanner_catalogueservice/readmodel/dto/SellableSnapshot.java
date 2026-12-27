package shrinejar.roomscanner_catalogueservice.readmodel.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * What a room sells for right now, as Booking and payment published it in price:v1:{roomId}. Shown as "sellable"
 * on a room's details; never stored by this service.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SellableSnapshot(
    Money pricePerNight,
    int baseQuantity,
    DiscountSnapshot discount,
    OffsetDateTime asOf) {}
