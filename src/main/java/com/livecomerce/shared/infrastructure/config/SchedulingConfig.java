package com.livecomerce.shared.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} for the whole application. It must live in a module that is never
 * removed: every scheduled job (live feed reconciliation, stale lives, reservation expiry, cart
 * stock depletion, store ranking) silently stops running if no configuration enables scheduling.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
