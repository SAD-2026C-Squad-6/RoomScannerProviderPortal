package shrinejar.roomscanner_bookingservice.shared.logging;

import java.util.Map;

/**
 * The only way to report a problem that needs a person. Today it writes an ERROR line to the ATTENTION logger, so
 * searching the log for ATTENTION finds every one; an email or a dashboard later would change no caller.
 */
public interface AttentionLog {

    /** Raises one entry. Details are what a person needs to act, e.g. the topic, key and error. */
    void raise(AttentionCode code, Map<String, ?> details);
}
