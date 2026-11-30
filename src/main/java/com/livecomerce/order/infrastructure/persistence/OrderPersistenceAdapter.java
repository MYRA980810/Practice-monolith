package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.application.port.out.SearchOrdersPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemStatus;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.order.domain.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OrderPersistenceAdapter implements LoadOrderPort, SaveOrderPort, SearchOrdersPort {

    private final OrderJpaRepository repository;

    @Override
    public Optional<Order> loadById(UUID orderId) {
        return repository.findByIdWithItems(orderId);
    }

    @Override
    public Optional<Order> loadActiveByBuyerAndLive(UUID buyerId, UUID liveSessionId) {
        return repository.findActiveByBuyerAndLive(buyerId, liveSessionId, OrderStatus.OPEN);
    }

    @Override
    public List<Order> loadReadyToShipByLive(UUID sellerId, UUID liveId) {
        return repository.findReadyToShipByLive(sellerId, liveId, OrderStatus.PAID);
    }

    @Override
    public List<Order> loadOrdersWithExpiredReservations() {
        return repository.findOrdersWithExpiredReservations(OrderItemStatus.RESERVED);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Order> searchBySeller(UUID sellerId, OrderListFilter filter, Pageable pageable) {
        return search(OrderListSpecifications.soldBy(sellerId, filter), pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Order> searchByBuyer(UUID buyerId, OrderListFilter filter, Pageable pageable) {
        return search(OrderListSpecifications.boughtBy(buyerId, filter), pageable);
    }

    /**
     * The page of orders is selected in SQL without fetching the items (a collection fetch join
     * would make Hibernate paginate in memory), then that page's orders are re-read with their
     * items in one query and put back in page order: page + count + items, whatever the page size.
     * An order deleted between the two reads is skipped (the page is then one short) rather than
     * returned as {@code null}.
     */
    @SuppressWarnings("null")
    private Page<Order> search(Specification<Order> specification, Pageable pageable) {
        var page = repository.findAll(specification, pageable);
        if (page.isEmpty()) {
            return page;
        }
        var ids = page.getContent().stream().map(Order::getId).toList();
        Map<UUID, Order> withItemsById = new HashMap<>();
        repository.findAllWithItemsByIdIn(ids).forEach(order -> withItemsById.put(order.getId(), order));
        var ordered = ids.stream().map(withItemsById::get).filter(Objects::nonNull).toList();
        return new PageImpl<>(ordered, pageable, page.getTotalElements());
    }

    @Override
    @SuppressWarnings("null")
    public Order save(Order order) {
        return repository.save(order);
    }
}
