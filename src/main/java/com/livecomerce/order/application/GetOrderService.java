package com.livecomerce.order.application;

import com.livecomerce.order.application.port.in.GetOrderUseCase;
import com.livecomerce.order.application.port.out.LoadLiveProductImagePort;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.domain.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetOrderService implements GetOrderUseCase {

    private final LoadOrderPort loadOrderPort;
    private final LoadLiveProductImagePort loadLiveProductImagePort;

    @Override
    public Order getById(UUID orderId, UUID callerId) {
        var order = loadOrderPort.loadById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        boolean isBuyer  = order.getBuyerId().equals(callerId);
        boolean isSeller = order.getSellerId().equals(callerId);
        if (!isBuyer && !isSeller) {
            throw new AccessDeniedException("Order does not belong to user");
        }

        return order;
    }

    @Override
    public Optional<Order> getActiveOrder(UUID buyerId, UUID liveSessionId) {
        return loadOrderPort.loadActiveByBuyerAndLive(buyerId, liveSessionId);
    }

    @Override
    public ReadyToShipResult getReadyToShipByLive(UUID sellerId, UUID liveId) {
        var orders = loadOrderPort.loadReadyToShipByLive(sellerId, liveId);
        if (orders.isEmpty()) {
            return new ReadyToShipResult(orders, Map.of());
        }

        Set<UUID> productIds = orders.stream()
                .flatMap(order -> order.getItems().stream())
                .map(item -> item.getProductId())
                .collect(Collectors.toSet());

        var imageUrlByProductId = loadLiveProductImagePort.findImageUrls(liveId, productIds);
        return new ReadyToShipResult(orders, imageUrlByProductId);
    }
}
