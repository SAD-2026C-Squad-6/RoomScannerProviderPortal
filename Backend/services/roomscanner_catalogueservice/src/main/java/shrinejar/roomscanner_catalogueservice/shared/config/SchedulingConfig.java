package shrinejar.roomscanner_catalogueservice.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled jobs. Kept off the application class so web tests do not start them. */
@Configuration
@EnableScheduling
class SchedulingConfig {}
