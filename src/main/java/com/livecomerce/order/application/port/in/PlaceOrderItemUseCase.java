package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;
import java.util.UUID;

public interface PlaceOrderItemUseCase {

    Order placeItem(PlaceOrderItemCommand command);

    /**
     * Build with {@link #forLive} or {@link #forStore}.
     * <ul>
     *   <li>LIVE: built by the {@code live} module from the live itself — it carries the live's
     *       seller, the live and the live product's snapshot (name, price, currency).</li>
     *   <li>STORE: carries only what the buyer chooses (product, variant, quantity). The store,
     *       seller, name, price and currency are resolved by the service from the catalog and the
     *       store, so a caller can never pick them; a STORE item never belongs to a live.</li>
     * </ul>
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
            if (salesChannel == SalesChannel.STORE) {
                if (sellerId != null || storeId != null || liveSessionId != null
                        || productName != null || unitPrice != null || currency != null) {
                    throw new IllegalArgumentException(
                            "A STORE order item never carries a caller-supplied seller, store, live, name, "
                                    + "price or currency: they are resolved from the catalog");
                }
                if (productId == null || variantId == null) {
                    throw new IllegalArgumentException("A STORE order item requires a product and a variant");
                }
            }
        }

        public static PlaceOrderItemCommand forLive(UUID buyerId, UUID sellerId, UUID liveSessionId,
                                                    UUID productId, UUID variantId, String productName,
                                                    BigDecimal unitPrice, String currency, int quantity,
                                                    OrderItemType itemType) {
            return new PlaceOrderItemCommand(buyerId, SalesChannel.LIVE, sellerId, null, liveSessionId,
                    productId, variantId, productName, unitPrice, currency, quantity, itemType);
        }

        public static PlaceOrderItemCommand forStore(UUID buyerId, UUID productId, UUID variantId, int quantity) {
            return new PlaceOrderItemCommand(buyerId, SalesChannel.STORE, null, null, null,
                    productId, variantId, null, null, null, quantity, OrderItemType.PRODUCT);
        }
    }
}
