package com.livecomerce.order.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An order as returned by the API. {@code serviceFee} is the buyer service fee (0 for LIVE orders)
 * and {@code total} what the buyer pays: the items still in the order plus that fee; both are
 * shown to buyer and seller alike. The frozen commission ({@code commissionRate},
 * {@code commissionAmount}) is the seller's business: it is only filled by {@link #forSeller} and
 * omitted from the JSON otherwise, so buyers never see it.
 */
public record OrderResponse(
        UUID id,
        UUID buyerId,
        UUID storeId,
        UUID sellerId,
        SalesChannel salesChannel,
        UUID liveSessionId,
        OrderStatus status,
        String currency,
        BigDecimal serviceFee,
        BigDecimal total,
        String shippingAddress,
        String trackingNumber,
        List<OrderItemResponse> items,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal commissionRate,
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal commissionAmount
) {
    /** Buyer-safe view: no commission. */
    public static OrderResponse from(Order order) {
        return from(order, Map.of());
    }

    /** Buyer-safe view: no commission. */
    public static OrderResponse from(Order order, Map<UUID, String> imageUrlByProductId) {
        return build(order, imageUrlByProductId, false);
    }

    /** The order's seller view: includes the frozen commission (null fields until PAID). */
    public static OrderResponse forSeller(Order order) {
        return forSeller(order, Map.of());
    }

    /** The order's seller view: includes the frozen commission (null fields until PAID). */
    public static OrderResponse forSeller(Order order, Map<UUID, String> imageUrlByProductId) {
        return build(order, imageUrlByProductId, true);
    }

    private static OrderResponse build(Order order, Map<UUID, String> imageUrlByProductId, boolean withCommission) {
        return new OrderResponse(
                order.getId(),
                order.getBuyerId(),
                order.getStoreId(),
                order.getSellerId(),
                order.getSalesChannel(),
                order.getLiveSessionId(),
                order.getStatus(),
                order.getCurrency(),
                order.getBuyerServiceFee(),
                order.total(),
                order.getShippingAddress(),
                order.getTrackingNumber(),
                order.getItems().stream()
                        .map(item -> OrderItemResponse.from(item, imageUrlByProductId.get(item.getProductId())))
                        .toList(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                withCommission ? order.getCommissionRate() : null,
                withCommission ? order.getCommissionAmount() : null
        );
    }
}
