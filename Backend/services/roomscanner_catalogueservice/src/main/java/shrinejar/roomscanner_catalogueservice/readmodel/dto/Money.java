package shrinejar.roomscanner_catalogueservice.readmodel.dto;

/** An amount in whole minor units (cents), as Booking and payment keeps it. */
public record Money(long amount, String currency) {}
