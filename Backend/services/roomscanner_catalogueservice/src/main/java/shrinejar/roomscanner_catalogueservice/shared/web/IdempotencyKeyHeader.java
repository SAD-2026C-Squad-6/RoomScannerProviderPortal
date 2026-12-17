package shrinejar.roomscanner_catalogueservice.shared.web;

/** Optional header on creates: the same key from the same provider never creates twice (R13). */
public final class IdempotencyKeyHeader {

    public static final String NAME = "Idempotency-Key";

    private IdempotencyKeyHeader() {}
}
