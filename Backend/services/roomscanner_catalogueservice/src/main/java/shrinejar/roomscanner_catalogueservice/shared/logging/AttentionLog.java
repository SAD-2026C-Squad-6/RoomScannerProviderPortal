package shrinejar.roomscanner_catalogueservice.shared.logging;

import java.util.Map;

/**
 * The only way to report a problem that needs a person. Today it writes an ERROR line to the ATTENTION logger, so
 * a search of the log for ATTENTION finds every one; an email or a dashboard later would change no caller.
 * Ordinary faults the service handles itself (a Redis timeout, CP silent after its resends) are WARN lines instead.
 */
public interface AttentionLog {

    /** Raises one entry. Details are what a person needs to act, e.g. roomId and requestId for ARCHIVE_STUCK. */
    void raise(AttentionCode code, Map<String, ?> details);
}
