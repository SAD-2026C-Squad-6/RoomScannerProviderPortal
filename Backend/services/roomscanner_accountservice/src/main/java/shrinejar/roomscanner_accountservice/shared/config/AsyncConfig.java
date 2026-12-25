package shrinejar.roomscanner_accountservice.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Async, which runs a method in the background, and @Scheduled, which runs one again and again. */
@Configuration
@EnableAsync
@EnableScheduling
class AsyncConfig {}
