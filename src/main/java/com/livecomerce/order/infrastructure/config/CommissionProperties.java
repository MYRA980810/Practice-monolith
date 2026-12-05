package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.domain.CommissionTier;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * Commission curves per channel ({@code commission.live.tiers}, {@code commission.store.tiers}).
 * Each tier is {@code min-monthly-gmv} (MXN, inclusive) and {@code rate} (fraction). Validation is
 * done by {@link com.livecomerce.order.domain.CommissionSchedule} when {@link CommissionScheduleAdapter} is built.
 */
@ConfigurationProperties(prefix = "commission")
public record CommissionProperties(Channel live, Channel store) {

    public record Channel(List<Tier> tiers) {}

    public record Tier(BigDecimal minMonthlyGmv, BigDecimal rate) {

        CommissionTier toDomain() {
            if (minMonthlyGmv == null || rate == null) {
                throw new IllegalArgumentException("Every commission tier needs min-monthly-gmv and rate");
            }
            return new CommissionTier(minMonthlyGmv, rate);
        }
    }
}
