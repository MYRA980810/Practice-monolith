package com.livecomerce.order.application;

import com.livecomerce.order.LoadStoreSellerPort;
import com.livecomerce.order.StockReservationPort;
import com.livecomerce.order.application.port.in.PlaceCartOrderUseCase;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.domain.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places exactly one {@link Order} per store checkout, with N items from N
 * input lines, saved once. Unlike {@code PlaceOrderItemService}, this never
 * looks up an existing open order to append to — a cart checkout always
 * opens a fresh STORE Order (design D2: a STORE order never belongs to a
 * live, see {@code Order.openForStore}). The seller is always the store
 * owner, resolved server-side through {@link LoadStoreSellerPort}, and the
 * store must be open for sales.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PlaceCartOrderService implements PlaceCartOrderUseCase {

    private final SaveOrderPort saveOrderPort;
    private final StockReservationPort stockReservationPort;
    private final LoadStoreSellerPort loadStoreSellerPort;

    @Value("${order.reservation.ttl-minutes:10}")
    private int ttlMinutes;

    @Override
    public Order placeOrder(PlaceCartOrderCommand command) {
        var sellerId = loadStoreSellerPort.findSellerIdOfOpenStore(command.storeId())
                .orElseThrow(() -> new StoreNotOpenException(command.storeId()));
        var order = Order.openForStore(command.buyerId(), sellerId, command.storeId(), command.currency());

        for (var line : command.lines()) {
            if (line.variantId() != null) {
                stockReservationPort.reserve(new StockReservationPort.ReserveStockCommand(
                        line.variantId(), line.quantity()));
            }

            order.addItem(
                    line.productId(),
                    line.variantId(),
                    line.productName(),
                    line.unitPrice(),
                    command.currency(),
                    line.quantity(),
                    ttlMinutes,
                    line.itemType());
        }

        return saveOrderPort.save(order);
    }
}
