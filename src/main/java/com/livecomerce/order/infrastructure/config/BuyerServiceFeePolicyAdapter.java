package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.application.port.out.LoadBuyerServiceFeePolicyPort;
import com.livecomerce.order.domain.BuyerServiceFeePolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Builds the {@link BuyerServiceFeePolicy} from configuration once, when this bean is created, so
 * an invalid fee fails startup.
 */
@Component
@EnableConfigurationProperties(BuyerServiceFeeProperties.class)
class BuyerServiceFeePolicyAdapter implements LoadBuyerServiceFeePolicyPort {

    private final BuyerServiceFeePolicy policy;

    BuyerServiceFeePolicyAdapter(BuyerServiceFeeProperties properties) {
        this.policy = new BuyerServiceFeePolicy(properties.store());
    }

    @Override
    public BuyerServiceFeePolicy loadBuyerServiceFeePolicy() {
        return policy;
    }
}
