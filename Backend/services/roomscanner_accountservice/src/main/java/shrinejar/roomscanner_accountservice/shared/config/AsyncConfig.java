package shrinejar.roomscanner_accountservice.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Turns on @Async, which runs a method in the background. */
@Configuration
@EnableAsync
class AsyncConfig {}
