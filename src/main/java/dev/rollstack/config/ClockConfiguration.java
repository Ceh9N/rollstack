package dev.rollstack.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ClockConfiguration {

    /** Timestamps are stored in UTC; screens convert them to local time. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
