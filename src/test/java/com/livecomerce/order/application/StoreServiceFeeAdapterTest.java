package com.livecomerce.order.application;

import com.livecomerce.order.domain.BuyerServiceFeePolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class StoreServiceFeeAdapterTest {

    @Test
    void disclosesTheFeeThatStoreOrdersAreOpenedWith() {
        var adapter = new StoreServiceFeeAdapter(() -> new BuyerServiceFeePolicy(new BigDecimal("3.5")));

        assertThat(adapter.storeOrderServiceFee()).isEqualTo(new BigDecimal("3.50"));
    }
}
