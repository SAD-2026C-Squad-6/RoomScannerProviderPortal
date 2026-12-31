package shrinejar.roomscanner_bookingservice.partner;

/** A request that was answered: the hash of its operation and data, and the reply as it was sent. */
record ProcessedRequest(String bodyHash, String reply) {}
