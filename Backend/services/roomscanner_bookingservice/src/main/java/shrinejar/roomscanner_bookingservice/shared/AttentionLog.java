package shrinejar.roomscanner_bookingservice.shared;

import java.util.Map;

/**
 * Problems that need a person (Research Board, Logging and alerts). Callers use raise(code, details) and never
 * write attention entries any other way; to find them, search the log for ATTENTION. Codes: DLQ_MESSAGE,
 * EVENT_RETRY_EXHAUSTED, READ_MODEL_KEY_MISSING, ARCHIVE_STUCK. Replacing the implementation (an email, a
 * dashboard) changes no caller.
 */
public interface AttentionLog {

	void raise(String code, Map<String, Object> details);
}
