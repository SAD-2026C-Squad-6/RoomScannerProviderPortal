package shrinejar.roomscanner_catalogueservice.partner;

/** CP did not answer, even after the last resend. A reply that still arrives later is dropped. */
public class PartnerUnavailableException extends RuntimeException {

    public PartnerUnavailableException(String message) {
        super(message);
    }
}
