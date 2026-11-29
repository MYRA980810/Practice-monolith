package com.livecomerce.order.application;

import com.livecomerce.order.StoreServiceFeePort;
import com.livecomerce.order.domain.BuyerServiceFeePolicy;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Implements {@link StoreServiceFeePort} with the same policy that prices STORE orders. */
@Component
@RequiredArgsConstructor
class StoreServiceFeeAdapter implements StoreServiceFeePort {

    private final BuyerServiceFeePolicy buyerServiceFeePolicy;

    @Override
    public BigDecimal storeOrderServiceFee() {
        return buyerServiceFeePolicy.feeFor(SalesChannel.STORE);
    }
}
