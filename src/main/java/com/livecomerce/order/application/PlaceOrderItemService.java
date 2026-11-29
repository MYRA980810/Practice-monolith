package com.livecomerce.order.application;

import com.livecomerce.order.LoadStoreSellerPort;
import com.livecomerce.order.application.port.in.PlaceOrderItemUseCase;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.LoadStoreIdPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.StockReservationPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PlaceOrderItemService implements PlaceOrderItemUseCase {

    private final LoadOrderPort loadOrderPort;
    private final SaveOrderPort saveOrderPort;
    private final StockReservationPort stockReservationPort;
    private final LoadStoreSellerPort loadStoreSellerPort;
    private final LoadStoreIdPort loadStoreIdPort;

    @Value("${order.reservation.ttl-minutes:10}")
    private int ttlMinutes;

    @Override
    public Order placeItem(PlaceOrderItemCommand command) {
        var sellerId = resolveSellerId(command);

        var order = findActiveOrder(command)
                .map(existing -> requireSameSeller(existing, sellerId))
                .orElseGet(() -> open(command, sellerId));

        if (command.variantId() != null) {
            stockReservationPort.reserve(new StockReservationPort.ReserveStockCommand(
                    command.variantId(), command.quantity()));
        }

        order.addItem(
                command.productId(),
                command.variantId(),
                command.productName(),
                command.unitPrice(),
                command.currency(),
                command.quantity(),
                ttlMinutes,
                command.itemType());

        return saveOrderPort.save(order);
    }

    /** LIVE: the live's seller (set by the live module). STORE: always the store owner. */
    private UUID resolveSellerId(PlaceOrderItemCommand command) {
        if (command.salesChannel() == SalesChannel.LIVE) {
            return command.sellerId();
        }
        return loadStoreSellerPort.findSellerIdByStoreId(command.storeId())
                .orElseThrow(() -> StoreNotFoundException.byStoreId(command.storeId()));
    }

    private Optional<Order> findActiveOrder(PlaceOrderItemCommand command) {
        if (command.liveSessionId() == null) {
            return Optional.empty();
        }
        return loadOrderPort.loadActiveByBuyerAndLive(command.buyerId(), command.liveSessionId());
    }

    private static Order requireSameSeller(Order existing, UUID sellerId) {
        if (!existing.getSellerId().equals(sellerId)) {
            throw new OrderSellerMismatchException(existing.getId());
        }
        return existing;
    }

    private Order open(PlaceOrderItemCommand command, UUID sellerId) {
        if (command.salesChannel() == SalesChannel.LIVE) {
            // Legacy attribution: readers still keyed on store_id (analytics, reviews, seller
            // order access) see live orders under the seller's store until they move to seller_id.
            var sellerStoreId = loadStoreIdPort.findStoreIdByUserId(sellerId).orElse(null);
            return Order.openForLive(command.buyerId(), sellerId, command.liveSessionId(), sellerStoreId,
                    command.currency());
        }
        return Order.openForStore(command.buyerId(), sellerId, command.storeId(), command.liveSessionId(),
                command.currency());
    }
}
