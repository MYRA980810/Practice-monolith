package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BuyerServiceFeePolicyTest {

    @Test
    void storeChannel_paysTheConfiguredFee() {
        var policy = new BuyerServiceFeePolicy(new BigDecimal("2.00"));

        assertThat(policy.feeFor(SalesChannel.STORE)).isEqualByComparingTo("2.00");
    }

    @Test
    void liveChannel_neverPaysAFee() {
        var policy = new BuyerServiceFeePolicy(new BigDecimal("2.00"));

        assertThat(policy.feeFor(SalesChannel.LIVE)).isEqualByComparingTo("0.00");
        assertThat(policy.feeFor(SalesChannel.LIVE).scale()).isEqualTo(2);
    }

    @Test
    void fee_isNormalizedToTwoDecimals() {
        var policy = new BuyerServiceFeePolicy(new BigDecimal("2"));

        assertThat(policy.storeOrderFee()).isEqualTo(new BigDecimal("2.00"));
    }

    @Test
    void zeroFee_isAllowed() {
        assertThat(new BuyerServiceFeePolicy(BigDecimal.ZERO).feeFor(SalesChannel.STORE))
                .isEqualByComparingTo("0.00");
    }

    @Test
    void negativeFee_isRejected() {
        assertThatThrownBy(() -> new BuyerServiceFeePolicy(new BigDecimal("-0.01")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void moreThanTwoDecimals_isRejected() {
        assertThatThrownBy(() -> new BuyerServiceFeePolicy(new BigDecimal("2.005")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingFee_isRejected() {
        assertThatThrownBy(() -> new BuyerServiceFeePolicy(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
