package com.livecomerce.order.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** The approved commission curves (same values as the application.yml defaults). */
public final class CommissionScheduleFixtures {

    private CommissionScheduleFixtures() {}

    public static CommissionSchedule approved() {
        return new CommissionSchedule(Map.of(
                SalesChannel.LIVE, List.of(
                        tier("0", "0.08"),
                        tier("15000", "0.05"),
                        tier("50000", "0.03"),
                        tier("150000", "0.015")),
                SalesChannel.STORE, List.of(
                        tier("0", "0.075"),
                        tier("15000", "0.065"),
                        tier("50000", "0.055"))));
    }

    public static CommissionTier tier(String minMonthlyGmv, String rate) {
        return new CommissionTier(new BigDecimal(minMonthlyGmv), new BigDecimal(rate));
    }
}
