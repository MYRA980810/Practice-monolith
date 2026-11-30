package com.livecomerce.order.application.port.out;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Paginated order lists scoped to one party. The scoping id is always the authenticated user;
 * returned orders have their items loaded (no lazy load per order).
 */
public interface SearchOrdersPort {

    /** Orders whose {@code orders.seller_id} is {@code sellerId}, matching {@code filter}. */
    Page<Order> searchBySeller(UUID sellerId, OrderListFilter filter, Pageable pageable);

    /** Orders whose {@code orders.buyer_id} is {@code buyerId}, matching {@code filter}. */
    Page<Order> searchByBuyer(UUID buyerId, OrderListFilter filter, Pageable pageable);
}
