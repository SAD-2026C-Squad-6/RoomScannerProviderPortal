package shrinejar.roomscanner_catalogueservice.readmodel.dto;

/**
 * One room as the read model shows it. "sellable" is null when the read model has nothing for the room or does not
 * answer: show "check availability" then, never a made-up price. "availableQuantity" is the lowest free count over
 * the stay's nights, and null without a stay or without data.
 */
public record RoomOffer(SellableSnapshot sellable, Integer availableQuantity) {

    public static final RoomOffer CHECK_AVAILABILITY = new RoomOffer(null, null);

    /** False when the room must be shown as "check availability". */
    public boolean known() {
        return sellable != null;
    }
}
