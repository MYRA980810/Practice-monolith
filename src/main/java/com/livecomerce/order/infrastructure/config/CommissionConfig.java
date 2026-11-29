package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.domain.CommissionSchedule;
import com.livecomerce.order.domain.CommissionTier;
import com.livecomerce.order.domain.SalesChannel;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.EnumMap;
import java.util.List;

/** Builds the {@link CommissionSchedule} from configuration; an invalid curve fails startup. */
@Configuration
@EnableConfigurationProperties(CommissionProperties.class)
class CommissionConfig {

    @Bean
    CommissionSchedule commissionSchedule(CommissionProperties properties) {
        var tiers = new EnumMap<SalesChannel, List<CommissionTier>>(SalesChannel.class);
        put(tiers, SalesChannel.LIVE, properties.live());
        put(tiers, SalesChannel.STORE, properties.store());
        return new CommissionSchedule(tiers);
    }

    private static void put(EnumMap<SalesChannel, List<CommissionTier>> tiers,
                            SalesChannel channel, CommissionProperties.Channel config) {
        if (config != null && config.tiers() != null) {
            tiers.put(channel, config.tiers().stream().map(CommissionProperties.Tier::toDomain).toList());
        }
    }
}
