package shrinejar.roomscanner_bookingservice.shared.logging;

import java.util.Map;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Writes attention entries as ERROR lines on the ATTENTION logger: "DLQ_MESSAGE {error=..., key=...}". */
@Component
class LoggerAttentionLog implements AttentionLog {

    private static final Logger log = LoggerFactory.getLogger("ATTENTION");

    @Override
    public void raise(AttentionCode code, Map<String, ?> details) {
        // Sorted by name, so the same problem always reads the same way
        log.error("{} {}", code, new TreeMap<>(details));
    }
}
