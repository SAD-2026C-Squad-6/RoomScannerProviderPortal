package shrinejar.roomscanner_bookingservice.inventory.dto;

/** How many of the room exist. Null when the field is missing, which is refused. */
public record QuantityRequest(Integer baseQuantity) {}
