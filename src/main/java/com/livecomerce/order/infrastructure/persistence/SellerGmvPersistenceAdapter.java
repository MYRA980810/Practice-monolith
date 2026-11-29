package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.domain.OrderItemStatus;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * GMV for the commission tier: PAID product items only, never {@link OrderItemType#SHIPPING}.
 * Backed by {@code idx_orders_seller_channel_paid_at} ({@code orders(seller_id, sales_channel, paid_at)}).
 */
@Component
@RequiredArgsConstructor
class SellerGmvPersistenceAdapter implements LoadSellerGmvPort {

    /** Orders that count as sold. CANCELLED (and still-OPEN) orders never do. */
    private static final List<OrderStatus> SOLD = List.of(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DELIVERED);

    private final OrderJpaRepository repository;

    @Override
    public BigDecimal sumPaidGmv(UUID sellerId, SalesChannel channel, OffsetDateTime since, UUID excludedOrderId) {
        var gmv = excludedOrderId == null
                ? repository.sumPaidGmv(sellerId, channel, SOLD, since, OrderItemStatus.PAID, OrderItemType.SHIPPING)
                : repository.sumPaidGmvExcluding(sellerId, channel, SOLD, since, OrderItemStatus.PAID,
                        OrderItemType.SHIPPING, excludedOrderId);
        return gmv != null ? gmv : BigDecimal.ZERO;
    }
}
