package com.livecomerce.order.application.port.out;

import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** The seller's GMV in one channel, read locally from {@code order} (no cross-module call). */
public interface LoadSellerGmvPort {

    /**
     * Sum of the PAID product items' subtotals (never SHIPPING items) of the seller's orders in
     * {@code channel} that are PAID, SHIPPED or DELIVERED and became paid at or after {@code since}.
     *
     * @param excludedOrderId an order to leave out (the one being paid right now), or {@code null}
     * @return the GMV in MXN, {@code 0} when there are no sales — never {@code null}
     */
    BigDecimal sumPaidGmv(UUID sellerId, SalesChannel channel, OffsetDateTime since, UUID excludedOrderId);
}
