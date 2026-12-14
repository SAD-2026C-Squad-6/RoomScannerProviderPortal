package shrinejar.roomscanner_catalogueservice.room.dto;

/** Why a room's price, package and base quantity are not shown (C8). Booking's read model will supply them. */
public enum PriceStatus {
    /** The room is DRAFT: Booking and payment has not accepted its price and quantity yet. */
    BEING_SET_UP,
    /** The read model has no entry or cannot be read. Every other room, until this service reads it. */
    UNAVAILABLE
}
