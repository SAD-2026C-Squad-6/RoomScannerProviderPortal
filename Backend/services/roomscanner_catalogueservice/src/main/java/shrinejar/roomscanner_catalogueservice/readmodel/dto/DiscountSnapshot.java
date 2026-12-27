package shrinejar.roomscanner_catalogueservice.readmodel.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The discount package Booking and payment assigned to the room, for display only: the price actually charged is
 * worked out in Booking and payment's quote. "value" is a percentage for PERCENT, or minor units for FIXED.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DiscountSnapshot(
    UUID packageId,
    String name,
    String type,
    BigDecimal value,
    String currency,
    OffsetDateTime effectiveUntil) {}
