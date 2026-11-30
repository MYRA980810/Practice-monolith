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
 * An order as returned by the API, with its amount breakdown shown to buyer and seller alike:
 * {@code productsSubtotal} (non-expired product items), {@code shippingTotal} (non-expired
 * shipping items), {@code serviceFee} (the buyer service fee actually charged: 0 for LIVE orders,
 * CANCELLED orders and orders with nothing left to pay) and {@code total}, which always equals
 * {@code productsSubtotal + shippingTotal + serviceFee}. The frozen commission ({@code commissionRate},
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
        BigDecimal productsSubtotal,
        BigDecimal shippingTotal,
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
                order.productsSubtotal(),
                order.shippingTotal(),
                order.effectiveServiceFee(),
                order.total(),
                order.getShippingAddress(),
                order.getTrackingNumber(),
                order.getItems().stream()
                        .map(item -> OrderItemResponse.from(item, imageUrlFor(item.getProductId(), imageUrlByProductId)))
                        .toList(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                withCommission ? order.getCommissionRate() : null,
                withCommission ? order.getCommissionAmount() : null
        );
    }

    /** A SHIPPING item has no product: immutable maps ({@code Map.of()}) reject a null key. */
    private static String imageUrlFor(UUID productId, Map<UUID, String> imageUrlByProductId) {
        return productId == null ? null : imageUrlByProductId.get(productId);
    }
}
