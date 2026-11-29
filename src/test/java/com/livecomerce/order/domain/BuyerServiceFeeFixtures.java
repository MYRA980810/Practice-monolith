package com.livecomerce.order.domain;

import java.math.BigDecimal;

/** The approved buyer service fee (2.00 MXN per STORE order), for tests. */
public final class BuyerServiceFeeFixtures {

    private BuyerServiceFeeFixtures() {}

    public static BuyerServiceFeePolicy approved() {
        return new BuyerServiceFeePolicy(new BigDecimal("2.00"));
    }
}
