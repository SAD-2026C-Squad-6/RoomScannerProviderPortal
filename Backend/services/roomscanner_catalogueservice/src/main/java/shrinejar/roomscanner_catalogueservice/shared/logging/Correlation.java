package shrinejar.roomscanner_catalogueservice.shared.logging;

import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;

/**
 * The correlationId every log line carries while a request or message is handled (guide, "Ordinary logging"), so
 * one call can be followed across services. The log pattern prints it in square brackets.
 *
 * <pre>
 * try (Correlation.Scope scope = Correlation.open(message.correlationId())) {
 *     ... every line logged here carries the id ...
 * }
 * </pre>
 */
public final class Correlation {

    public static final String MDC_KEY = "correlationId";

    // Enough for UUIDs and the ids partners send ("req_search_1c90"); anything else could break a log line
    private static final Pattern ALLOWED = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private Correlation() {}

    /**
     * Puts the id in the log context until the scope closes, then restores what was there before. An id that is
     * missing or unsafe to print is replaced by a new one, so a line is never left without an id.
     */
    public static Scope open(String correlationId) {
        String previous = MDC.get(MDC_KEY);
        String id = usable(correlationId) ? correlationId : newId();
        MDC.put(MDC_KEY, id);
        return new Scope(id, previous);
    }

    /** The id of the request or message being handled, or null outside one. */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    static boolean usable(String correlationId) {
        return correlationId != null && ALLOWED.matcher(correlationId).matches();
    }

    static String newId() {
        return UUID.randomUUID().toString();
    }

    /** Closing it ends the request or message: the id leaves the log context. */
    public static final class Scope implements AutoCloseable {

        private final String id;
        private final String previous;

        private Scope(String id, String previous) {
            this.id = id;
            this.previous = previous;
        }

        public String id() {
            return id;
        }

        @Override
        public void close() {
            if (previous == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previous);
            }
        }
    }
}
