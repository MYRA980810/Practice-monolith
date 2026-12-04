package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.domain.CommissionSchedule;
import com.livecomerce.order.domain.CommissionTier;
import com.livecomerce.order.domain.SalesChannel;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;

/**
 * Builds the {@link CommissionSchedule} from configuration once, when this bean is created, so an
 * invalid curve fails startup.
 */
@Component
@EnableConfigurationProperties(CommissionProperties.class)
class CommissionScheduleAdapter implements LoadCommissionSchedulePort {

    private final CommissionSchedule schedule;

    CommissionScheduleAdapter(CommissionProperties properties) {
        var tiers = new EnumMap<SalesChannel, List<CommissionTier>>(SalesChannel.class);
        put(tiers, SalesChannel.LIVE, properties.live());
        put(tiers, SalesChannel.STORE, properties.store());
        this.schedule = new CommissionSchedule(tiers);
    }

    @Override
    public CommissionSchedule loadCommissionSchedule() {
        return schedule;
    }

    private static void put(EnumMap<SalesChannel, List<CommissionTier>> tiers,
                            SalesChannel channel, CommissionProperties.Channel config) {
        if (config != null && config.tiers() != null) {
            tiers.put(channel, config.tiers().stream().map(CommissionProperties.Tier::toDomain).toList());
        }
    }
}
