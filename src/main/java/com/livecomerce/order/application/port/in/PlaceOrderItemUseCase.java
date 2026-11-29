package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;
import java.util.UUID;

public interface PlaceOrderItemUseCase {

    Order placeItem(PlaceOrderItemCommand command);

    /**
     * Build with {@link #forLive} or {@link #forStore}. A LIVE command carries the live's seller
     * (resolved by the {@code live} module from the live itself); a STORE command never carries a
     * seller — the service resolves it from the store owner, so a caller cannot pick it.
     */
    record PlaceOrderItemCommand(
            UUID buyerId,
            SalesChannel salesChannel,
            UUID sellerId,
            UUID storeId,
            UUID liveSessionId,
            UUID productId,
            UUID variantId,
            String productName,
            BigDecimal unitPrice,
            String currency,
            int quantity,
            OrderItemType itemType
    ) {
        public PlaceOrderItemCommand {
            if (salesChannel == null) {
                throw new IllegalArgumentException("salesChannel is required");
            }
            if (salesChannel == SalesChannel.LIVE && (sellerId == null || liveSessionId == null)) {
                throw new IllegalArgumentException("A LIVE order item requires the live's seller and the live");
            }
            if (salesChannel == SalesChannel.STORE && (sellerId != null || storeId == null)) {
                throw new IllegalArgumentException(
                        "A STORE order item requires a store and never a caller-supplied seller");
            }
        }

        public static PlaceOrderItemCommand forLive(UUID buyerId, UUID sellerId, UUID liveSessionId,
                                                    UUID productId, UUID variantId, String productName,
                                                    BigDecimal unitPrice, String currency, int quantity,
                                                    OrderItemType itemType) {
            return new PlaceOrderItemCommand(buyerId, SalesChannel.LIVE, sellerId, null, liveSessionId,
                    productId, variantId, productName, unitPrice, currency, quantity, itemType);
        }

        public static PlaceOrderItemCommand forStore(UUID buyerId, UUID storeId, UUID liveSessionId,
                                                     UUID productId, UUID variantId, String productName,
                                                     BigDecimal unitPrice, String currency, int quantity,
                                                     OrderItemType itemType) {
            return new PlaceOrderItemCommand(buyerId, SalesChannel.STORE, null, storeId, liveSessionId,
                    productId, variantId, productName, unitPrice, currency, quantity, itemType);
        }
    }
}
