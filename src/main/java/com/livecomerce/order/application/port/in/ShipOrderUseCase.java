package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.Order;

import java.util.UUID;

public interface ShipOrderUseCase {

    Order ship(ShipOrderCommand command);

    /** {@code sellerId} is the authenticated user id (JWT); only the order's seller can ship it. */
    record ShipOrderCommand(UUID orderId, UUID sellerId, String trackingNumber) {}
}
