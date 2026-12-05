package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.domain.CommissionScheduleFixtures;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** The commission tiers are configuration; a bad curve must stop the application at startup. */
class CommissionScheduleAdapterTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CommissionScheduleAdapter.class);

    @Test
    void applicationYmlDefaults_areTheApprovedCurves() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var schedule = context.getBean(LoadCommissionSchedulePort.class).loadCommissionSchedule();
                    var approved = CommissionScheduleFixtures.approved();
                    for (var channel : SalesChannel.values()) {
                        assertThat(schedule.tiers(channel)).isEqualTo(approved.tiers(channel));
                    }
                });
    }

    @Test
    void validCustomCurves_bind() {
        runner.withPropertyValues(
                        "commission.live.tiers[0].min-monthly-gmv=0",
                        "commission.live.tiers[0].rate=0.10",
                        "commission.live.tiers[1].min-monthly-gmv=1000",
                        "commission.live.tiers[1].rate=0.02",
                        "commission.store.tiers[0].min-monthly-gmv=0",
                        "commission.store.tiers[0].rate=0.07")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var schedule = context.getBean(LoadCommissionSchedulePort.class).loadCommissionSchedule();
                    assertThat(schedule.rateFor(SalesChannel.LIVE, new BigDecimal("1000")))
                            .isEqualByComparingTo("0.02");
                });
    }

    @Test
    void descendingThresholds_failStartup() {
        runner.withPropertyValues(
                        "commission.live.tiers[0].min-monthly-gmv=0",
                        "commission.live.tiers[0].rate=0.08",
                        "commission.live.tiers[1].min-monthly-gmv=50000",
                        "commission.live.tiers[1].rate=0.05",
                        "commission.live.tiers[2].min-monthly-gmv=15000",
                        "commission.live.tiers[2].rate=0.03",
                        "commission.store.tiers[0].min-monthly-gmv=0",
                        "commission.store.tiers[0].rate=0.075")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("ascending"));
    }

    @Test
    void rateOutsideZeroToOne_failsStartup() {
        runner.withPropertyValues(
                        "commission.live.tiers[0].min-monthly-gmv=0",
                        "commission.live.tiers[0].rate=8",
                        "commission.store.tiers[0].min-monthly-gmv=0",
                        "commission.store.tiers[0].rate=0.075")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("rate"));
    }

    @Test
    void missingChannel_failsStartup() {
        runner.withPropertyValues(
                        "commission.live.tiers[0].min-monthly-gmv=0",
                        "commission.live.tiers[0].rate=0.08")
                .run(context -> assertThat(context).hasFailed());
    }
}
