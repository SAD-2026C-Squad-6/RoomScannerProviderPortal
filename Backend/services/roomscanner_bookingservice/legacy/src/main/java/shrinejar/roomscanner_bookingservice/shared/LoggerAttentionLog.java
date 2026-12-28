package shrinejar.roomscanner_bookingservice.shared;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Writes each attention entry at ERROR to the logger named ATTENTION, with its fixed code first. */
@Component
class LoggerAttentionLog implements AttentionLog {

	private static final Logger log = LoggerFactory.getLogger("ATTENTION");

	@Override
	public void raise(String code, Map<String, Object> details) {
		log.error("{} {}", code, details);
	}
}
