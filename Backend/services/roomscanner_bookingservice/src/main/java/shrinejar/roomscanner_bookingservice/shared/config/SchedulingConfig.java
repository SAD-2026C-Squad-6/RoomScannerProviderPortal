package shrinejar.roomscanner_bookingservice.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled jobs. */
@Configuration
@EnableScheduling
class SchedulingConfig {}
