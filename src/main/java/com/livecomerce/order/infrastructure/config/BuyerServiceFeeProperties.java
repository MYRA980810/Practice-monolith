package com.livecomerce.order.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Buyer service fee per STORE order ({@code order.service-fee.store}, MXN). Defaults to 2.00 when
 * unset. Validated ({@code >= 0}, at most 2 decimals) by
 * {@link com.livecomerce.order.domain.BuyerServiceFeePolicy} when {@link BuyerServiceFeePolicyAdapter}
 * is built, so an invalid amount fails startup.
 */
@ConfigurationProperties(prefix = "order.service-fee")
public record BuyerServiceFeeProperties(BigDecimal store) {

    static final BigDecimal DEFAULT_STORE_FEE = new BigDecimal("2.00");

    public BuyerServiceFeeProperties {
        if (store == null) {
            store = DEFAULT_STORE_FEE;
        }
    }
}
