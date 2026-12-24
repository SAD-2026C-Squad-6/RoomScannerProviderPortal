package shrinejar.roomscanner_catalogueservice.shared.logging;

import java.util.Map;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Writes attention entries as ERROR lines on the ATTENTION logger: "ARCHIVE_STUCK {attempts=3, roomId=...}". */
@Component
class LoggerAttentionLog implements AttentionLog {

    static final String LOGGER_NAME = "ATTENTION";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    @Override
    public void raise(AttentionCode code, Map<String, ?> details) {
        // Sorted by name, so the same problem always reads the same way and is easy to search for
        log.error("{} {}", code, details == null ? Map.of() : new TreeMap<>(details));
    }
}
