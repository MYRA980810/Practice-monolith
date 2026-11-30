package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Map;
import java.util.UUID;

/**
 * Paginated order lists of the authenticated seller or buyer, newest first ({@code createdAt}
 * desc, then {@code id} desc). The party id is always the authenticated user id (JWT), never a
 * client-supplied id, so another user's orders can never be listed. Any client sort is ignored.
 */
public interface ListOrdersUseCase {

    /** The orders sold by {@code sellerId} ({@code orders.seller_id}), with or without a store. */
    OrderPage listSellerOrders(UUID sellerId, OrderListFilter filter, Pageable pageable);

    /** The orders bought by {@code buyerId}. */
    OrderPage listBuyerOrders(UUID buyerId, OrderListFilter filter, Pageable pageable);

    /**
     * A page of orders plus their LIVE item images ({@code live_products.image_url}), loaded in
     * one batch for the whole page: live id → product id → image url.
     */
    record OrderPage(Page<Order> orders, Map<UUID, Map<UUID, String>> imageUrlsByLiveId) {

        /** Image urls by product id for one order's items; empty for STORE orders. */
        public Map<UUID, String> imageUrlsFor(Order order) {
            var liveId = order.getLiveSessionId();
            return liveId == null ? Map.of() : imageUrlsByLiveId.getOrDefault(liveId, Map.of());
        }
    }
}
