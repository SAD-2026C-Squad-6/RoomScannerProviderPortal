package shrinejar.roomscanner_bookingservice.inventory.helper;

public final class PriceCalculator {

    private PriceCalculator() {}

    /** What a percentage takes off, in cents, rounded half up. */
    public static long discount(long subtotal, int percentOff) {
        return (subtotal * percentOff + 50) / 100;
    }
}
