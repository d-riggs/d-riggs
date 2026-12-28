package com.douglas.riggs.recipe;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
class ViewConfig {

    /** View days are UTC days everywhere, so one clock is shared. Tests can replace it. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
