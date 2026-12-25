package com.twiggy.genie.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class SchedulingConfig {

    @Bean
    public Clock clock() {
        // Restaurant opening hours are evaluated in India local time.
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
