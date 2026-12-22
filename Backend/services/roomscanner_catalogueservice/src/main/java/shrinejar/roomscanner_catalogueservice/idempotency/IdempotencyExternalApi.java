package shrinejar.roomscanner_catalogueservice.idempotency;

import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Makes a create safe to repeat: a double-click or a retried request creates one record (US-0815, R13). */
public interface IdempotencyExternalApi {

    /**
     * @param key       the Idempotency-Key header, or null when the client sent none
     * @param operation what is being created and where, e.g. "POST /rooms"
     * @param body      the request body: a form, or the bytes of an uploaded file
     */
    record CreateRequest(UUID providerId, String key, String operation, Object body) {}

    /**
     * Runs the create, or returns the first result when this provider already used the key for the same request.
     * Without a key the create simply runs. A create that does not succeed releases its key, so the client can
     * correct the request and send it again.
     */
    <T> T once(CreateRequest request, Class<T> resultType, Predicate<T> succeeded, Supplier<T> create);
}
