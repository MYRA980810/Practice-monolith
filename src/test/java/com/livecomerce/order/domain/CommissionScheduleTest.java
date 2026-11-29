package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static com.livecomerce.order.domain.CommissionScheduleFixtures.tier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommissionScheduleTest {

    private final CommissionSchedule schedule = CommissionScheduleFixtures.approved();

    @ParameterizedTest(name = "LIVE monthly GMV {0} -> {1}")
    @CsvSource({
            "0,         0.08",
            "14999.99,  0.08",
            "15000,     0.05",   // a threshold belongs to the next tier
            "49999.99,  0.05",
            "50000,     0.03",
            "149999.99, 0.03",
            "150000,    0.015",
            "9999999,   0.015"
    })
    void liveTiers_eachThresholdBelongsToTheNextTier(String monthlyGmv, String expectedRate) {
        assertThat(schedule.rateFor(SalesChannel.LIVE, new BigDecimal(monthlyGmv)))
                .isEqualByComparingTo(expectedRate);
    }

    @ParameterizedTest(name = "STORE monthly GMV {0} -> {1}")
    @CsvSource({
            "0,        0.075",
            "14999.99, 0.075",
            "15000,    0.065",
            "49999.99, 0.065",
            "50000,    0.055",
            "9999999,  0.055"
    })
    void storeTiers_eachThresholdBelongsToTheNextTier(String monthlyGmv, String expectedRate) {
        assertThat(schedule.rateFor(SalesChannel.STORE, new BigDecimal(monthlyGmv)))
                .isEqualByComparingTo(expectedRate);
    }

    @ParameterizedTest(name = "90-day GMV {0} -> monthly {1}")
    @CsvSource({
            "0,        0.00",
            "45000,    15000.00",
            "44999.99, 14999.99",  // 14999.9966… is truncated, never rounded up into the next tier
            "100,      33.33",
            "100.01,   33.33"
    })
    void monthlyAverage_isTheNinetyDayGmvDividedByThree_truncated(String gmv90d, String expected) {
        assertThat(CommissionSchedule.monthlyAverage(new BigDecimal(gmv90d)))
                .isEqualByComparingTo(expected);
    }

    @Test
    void ninetyDayGmvJustBelowThreeTimesTheThreshold_staysInTheLowerTier() {
        var monthly = CommissionSchedule.monthlyAverage(new BigDecimal("44999.99"));

        assertThat(schedule.rateFor(SalesChannel.LIVE, monthly)).isEqualByComparingTo("0.08");
    }

    @Test
    void nextTier_isTheFollowingTier_orNullAtTheTop() {
        assertThat(schedule.nextTier(SalesChannel.LIVE, new BigDecimal("14999.99")))
                .isEqualTo(tier("15000", "0.05"));
        assertThat(schedule.nextTier(SalesChannel.LIVE, new BigDecimal("15000")))
                .isEqualTo(tier("50000", "0.03"));
        assertThat(schedule.nextTier(SalesChannel.LIVE, new BigDecimal("150000"))).isNull();
        assertThat(schedule.nextTier(SalesChannel.STORE, new BigDecimal("50000"))).isNull();
    }

    @Test
    void negativeGmv_isRejected() {
        assertThatThrownBy(() -> schedule.rateFor(SalesChannel.LIVE, new BigDecimal("-1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // --- validation (runs at startup when the schedule bean is built) ---

    @Test
    void everyChannelMustHaveTiers() {
        assertThatThrownBy(() -> new CommissionSchedule(Map.of(
                SalesChannel.LIVE, List.of(tier("0", "0.08")))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("STORE");
    }

    @Test
    void firstTierMustStartAtZero() {
        assertThatThrownBy(() -> scheduleWithLive(List.of(tier("100", "0.08"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("start at 0");
    }

    @Test
    void thresholdsMustBeStrictlyAscending() {
        assertThatThrownBy(() -> scheduleWithLive(List.of(
                tier("0", "0.08"), tier("50000", "0.05"), tier("15000", "0.03"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ascending");
        assertThatThrownBy(() -> scheduleWithLive(List.of(
                tier("0", "0.08"), tier("15000", "0.05"), tier("15000", "0.03"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ascending");
    }

    @Test
    void thresholdsMustHaveAtMostTwoDecimals() {
        assertThatThrownBy(() -> scheduleWithLive(List.of(tier("0", "0.08"), tier("15000.001", "0.05"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("decimals");
    }

    @ParameterizedTest(name = "rate {0} is rejected")
    @CsvSource({"0", "1", "-0.01", "1.5"})
    void ratesMustBeStrictlyBetweenZeroAndOne(String rate) {
        assertThatThrownBy(() -> scheduleWithLive(List.of(tier("0", rate))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rate");
    }

    @Test
    void ratesMustFitTheStoredPrecision() {
        // orders.commission_rate is NUMERIC(5,4)
        assertThatThrownBy(() -> scheduleWithLive(List.of(tier("0", "0.08125"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("decimals");
    }

    private static CommissionSchedule scheduleWithLive(List<CommissionTier> liveTiers) {
        return new CommissionSchedule(Map.of(
                SalesChannel.LIVE, liveTiers,
                SalesChannel.STORE, List.of(tier("0", "0.075"))));
    }
}
