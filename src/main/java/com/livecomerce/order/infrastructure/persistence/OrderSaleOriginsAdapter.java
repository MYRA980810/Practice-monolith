package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OrderSaleOriginsAdapter implements LoadOrderSaleOriginsPort {

    private final OrderJpaRepository repository;

    @Override
    public Map<UUID, SaleOrigin> loadSaleOrigins(Collection<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, SaleOrigin> origins = new HashMap<>();
        for (Object[] row : repository.findSaleOriginsByIdIn(orderIds)) {
            var channel = (SalesChannel) row[1] == SalesChannel.LIVE ? SaleOrigin.Channel.LIVE : SaleOrigin.Channel.STORE;
            var liveId = channel == SaleOrigin.Channel.LIVE ? (UUID) row[2] : null;
            origins.put((UUID) row[0], new SaleOrigin(channel, liveId));
        }
        return origins;
    }
}
