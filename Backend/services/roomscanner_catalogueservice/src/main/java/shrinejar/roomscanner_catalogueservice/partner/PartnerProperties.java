package shrinejar.roomscanner_catalogueservice.partner;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What the two teams agreed about talking over Kafka: the four topics, and how long to wait.
 *
 * @param requestsIn CP's requests to us
 * @param repliesOut our replies to them
 * @param requestsOut our requests to CP
 * @param repliesIn CP's replies to them
 * @param replyWaits how long to wait after the first send and after each resend, so one more entry is one more resend
 */
@ConfigurationProperties("app.partner")
record PartnerProperties(
    String requestsIn,
    String repliesOut,
    String requestsOut,
    String repliesIn,
    List<Duration> replyWaits) {

    PartnerProperties {
        if (replyWaits == null || replyWaits.isEmpty()) {
            throw new IllegalArgumentException("app.partner.reply-waits needs at least one wait");
        }
        replyWaits = List.copyOf(replyWaits);
    }
}
