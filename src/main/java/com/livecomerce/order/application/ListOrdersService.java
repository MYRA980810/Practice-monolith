package com.livecomerce.order.application;

import com.livecomerce.order.application.port.in.ListOrdersUseCase;
import com.livecomerce.order.application.port.out.LoadLiveProductImagePort;
import com.livecomerce.order.application.port.out.SearchOrdersPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListOrdersService implements ListOrdersUseCase {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final SearchOrdersPort searchOrdersPort;
    private final LoadLiveProductImagePort loadLiveProductImagePort;

    @Override
    public OrderPage listSellerOrders(UUID sellerId, OrderListFilter filter, Pageable pageable) {
        return withImages(searchOrdersPort.searchBySeller(sellerId, filter, newestFirst(pageable)));
    }

    @Override
    public OrderPage listBuyerOrders(UUID buyerId, OrderListFilter filter, Pageable pageable) {
        return withImages(searchOrdersPort.searchByBuyer(buyerId, filter, newestFirst(pageable)));
    }

    /** Keeps the requested page and size; the order is fixed so pages are stable. */
    private static Pageable newestFirst(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, DEFAULT_PAGE_SIZE, NEWEST_FIRST);
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST);
    }

    /** One image query for every live on the page (no N+1); STORE orders have no live image. */
    private OrderPage withImages(Page<Order> orders) {
        var liveOrders = orders.getContent().stream()
                .filter(order -> order.getLiveSessionId() != null)
                .toList();
        if (liveOrders.isEmpty()) {
            return new OrderPage(orders, Map.of());
        }
        Set<UUID> liveIds = liveOrders.stream()
                .map(Order::getLiveSessionId)
                .collect(Collectors.toSet());
        Set<UUID> productIds = liveOrders.stream()
                .flatMap(order -> order.getItems().stream())
                .map(item -> item.getProductId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return new OrderPage(orders, Map.of());
        }
        return new OrderPage(orders, loadLiveProductImagePort.findImageUrlsByLive(liveIds, productIds));
    }
}
