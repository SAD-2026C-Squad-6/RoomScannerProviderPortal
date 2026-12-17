package shrinejar.roomscanner_catalogueservice.idempotency;

/** What was saved for a key: the hash of the first request and its result as JSON. */
record StoredRequest(String requestHash, String response) {}
