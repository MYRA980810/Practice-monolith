package com.livecomerce.order.api;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID buyerId,
        UUID storeId,
        UUID sellerId,
        SalesChannel salesChannel,
        UUID liveSessionId,
        OrderStatus status,
        String currency,
        String shippingAddress,
        String trackingNumber,
        List<OrderItemResponse> items,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static OrderResponse from(Order order) {
        return from(order, Map.of());
    }

    public static OrderResponse from(Order order, Map<UUID, String> imageUrlByProductId) {
        return new OrderResponse(
                order.getId(),
                order.getBuyerId(),
                order.getStoreId(),
                order.getSellerId(),
                order.getSalesChannel(),
                order.getLiveSessionId(),
                order.getStatus(),
                order.getCurrency(),
                order.getShippingAddress(),
                order.getTrackingNumber(),
                order.getItems().stream()
                        .map(item -> OrderItemResponse.from(item, imageUrlByProductId.get(item.getProductId())))
                        .toList(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}
