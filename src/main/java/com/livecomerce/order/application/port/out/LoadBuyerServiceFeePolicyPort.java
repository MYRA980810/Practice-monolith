package com.livecomerce.order.application.port.out;

import com.livecomerce.order.domain.BuyerServiceFeePolicy;

/**
 * The configured {@link BuyerServiceFeePolicy}. The policy is a domain value (a record, so final):
 * it is reached through this port instead of being a Spring bean itself, because Spring Modulith's
 * observability proxies the beans of exposed module types and cannot subclass a final type.
 */
public interface LoadBuyerServiceFeePolicyPort {

    /** The policy built from configuration at startup — never {@code null}. */
    BuyerServiceFeePolicy loadBuyerServiceFeePolicy();
}
