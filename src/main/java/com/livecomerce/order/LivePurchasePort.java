package com.livecomerce.order;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;

import java.math.BigDecimal;
import java.util.UUID;

public interface LivePurchasePort {

    /**
     * @param sellerId the live's seller, read by the {@code live} module from the live itself —
     *                 never from the buyer's request. The order is a LIVE order of this seller.
     */
    record LivePurchaseCommand(
            UUID buyerId,
            UUID sellerId,
            UUID liveSessionId,
            UUID productId,
            UUID variantId,
            String productName,
            BigDecimal unitPrice,
            String currency,
            int quantity,
            OrderItemType itemType
    ) {}

    Order placeItem(LivePurchaseCommand command);
}
