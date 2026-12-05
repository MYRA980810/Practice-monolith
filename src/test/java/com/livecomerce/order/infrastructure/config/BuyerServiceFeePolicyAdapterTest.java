package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.application.port.out.LoadBuyerServiceFeePolicyPort;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The buyer service fee is configuration; an invalid amount must stop the application at startup. */
class BuyerServiceFeePolicyAdapterTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(BuyerServiceFeePolicyAdapter.class);

    @Test
    void applicationYmlDefault_isTwoPesosPerStoreOrder() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var policy = context.getBean(LoadBuyerServiceFeePolicyPort.class).loadBuyerServiceFeePolicy();
                    assertThat(policy.feeFor(SalesChannel.STORE)).isEqualByComparingTo("2.00");
                    assertThat(policy.feeFor(SalesChannel.LIVE)).isEqualByComparingTo("0.00");
                });
    }

    @Test
    void withoutConfiguration_defaultsToTwoPesos() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(LoadBuyerServiceFeePolicyPort.class).loadBuyerServiceFeePolicy().feeFor(SalesChannel.STORE))
                    .isEqualByComparingTo("2.00");
        });
    }

    @Test
    void customFee_binds() {
        runner.withPropertyValues("order.service-fee.store=3.50")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(LoadBuyerServiceFeePolicyPort.class).loadBuyerServiceFeePolicy().feeFor(SalesChannel.STORE))
                            .isEqualByComparingTo("3.50");
                });
    }

    @Test
    void negativeFee_failsStartup() {
        runner.withPropertyValues("order.service-fee.store=-1")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void feeWithMoreThanTwoDecimals_failsStartup() {
        runner.withPropertyValues("order.service-fee.store=2.001")
                .run(context -> assertThat(context).hasFailed());
    }
}
