package shrinejar.roomscanner_bookingservice.shared.enums;

/** Who ended a booking, with the names the website reads. */
public enum CancelledBy {

    CUSTOMER("CUSTOMER"),
    PROVIDER("RECEPTIONIST"),
    /** Nobody answered the request: its room was archived. For the guest that is the provider's doing. */
    SYSTEM("RECEPTIONIST");

    private final String partnerName;

    CancelledBy(String partnerName) {
        this.partnerName = partnerName;
    }

    /** What the contract with the Customer Portal calls it. */
    public String partnerName() {
        return partnerName;
    }
}
