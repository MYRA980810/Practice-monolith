package com.livecomerce.order.application;

import com.livecomerce.order.StoreServiceFeePort;
import com.livecomerce.order.application.port.out.LoadBuyerServiceFeePolicyPort;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Implements {@link StoreServiceFeePort} with the same policy that prices STORE orders. */
@Component
@RequiredArgsConstructor
class StoreServiceFeeAdapter implements StoreServiceFeePort {

    private final LoadBuyerServiceFeePolicyPort loadBuyerServiceFeePolicyPort;

    @Override
    public BigDecimal storeOrderServiceFee() {
        return loadBuyerServiceFeePolicyPort.loadBuyerServiceFeePolicy().feeFor(SalesChannel.STORE);
    }
}
