package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.Order;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface GetOrderUseCase {

    /**
     * {@code callerId} is the authenticated user id (JWT) — the caller must be either the
     * order's buyer or the order's seller ({@code orders.seller_id}; a seller without a store
     * still owns their live orders), otherwise
     * {@link org.springframework.security.access.AccessDeniedException} is thrown.
     */
    Order getById(UUID orderId, UUID callerId);

    Optional<Order> getActiveOrder(UUID buyerId, UUID liveSessionId);

    /**
     * Ready-to-ship orders (PAID) for one live, scoped to the orders whose
     * seller is {@code sellerId} — the authenticated user id (JWT), never a
     * client-supplied id. Works for sellers without a store. A foreign/unowned
     * {@code liveId} yields an empty result — no exception, no 403/404
     * (deliberate IDOR-safe design: the composite seller+live filter simply
     * matches zero rows).
     */
    ReadyToShipResult getReadyToShipByLive(UUID sellerId, UUID liveId);

    record ReadyToShipResult(List<Order> orders, Map<UUID, String> imageUrlByProductId) {}
}
