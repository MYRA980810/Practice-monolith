package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.domain.OrderItemStatus;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import com.livecomerce.shared.SaleDefinition;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * GMV for the commission tier: the sales of {@link SaleDefinition} (PAID product items of
 * PAID/SHIPPED/DELIVERED orders, never shipping), the same rule seller analytics report.
 * Backed by {@code idx_orders_seller_channel_paid_at} ({@code orders(seller_id, sales_channel, paid_at)}).
 */
@Component
@RequiredArgsConstructor
class SellerGmvPersistenceAdapter implements LoadSellerGmvPort {

    /** Orders that count as sold. CANCELLED (and still-OPEN) orders never do. */
    private static final List<OrderStatus> SOLD = SaleDefinition.SOLD_ORDER_STATUSES.stream()
            .map(OrderStatus::fromCode)
            .toList();
    private static final OrderItemStatus SOLD_ITEM = OrderItemStatus.fromCode(SaleDefinition.SOLD_ITEM_STATUS);
    private static final OrderItemType NON_SALE_ITEM = OrderItemType.fromCode(SaleDefinition.NON_SALE_ITEM_TYPE);

    private final OrderJpaRepository repository;

    @Override
    public BigDecimal sumPaidGmv(UUID sellerId, SalesChannel channel, OffsetDateTime since, UUID excludedOrderId) {
        var gmv = excludedOrderId == null
                ? repository.sumPaidGmv(sellerId, channel, SOLD, since, SOLD_ITEM, NON_SALE_ITEM)
                : repository.sumPaidGmvExcluding(sellerId, channel, SOLD, since, SOLD_ITEM, NON_SALE_ITEM,
                        excludedOrderId);
        return gmv != null ? gmv : BigDecimal.ZERO;
    }
}
