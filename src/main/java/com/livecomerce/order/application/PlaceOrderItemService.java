package com.livecomerce.order.application;

import com.livecomerce.order.LoadOrderableProductPort;
import com.livecomerce.order.LoadOrderableProductPort.OrderableProduct;
import com.livecomerce.order.LoadStoreSellerPort;
import com.livecomerce.order.application.port.in.PlaceOrderItemUseCase;
import com.livecomerce.order.application.port.out.LoadBuyerServiceFeePolicyPort;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.LoadStoreIdPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.StockReservationPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PlaceOrderItemService implements PlaceOrderItemUseCase {

    private static final Logger log = LoggerFactory.getLogger(PlaceOrderItemService.class);

    private final LoadOrderPort loadOrderPort;
    private final SaveOrderPort saveOrderPort;
    private final StockReservationPort stockReservationPort;
    private final LoadStoreSellerPort loadStoreSellerPort;
    private final LoadStoreIdPort loadStoreIdPort;
    private final LoadOrderableProductPort loadOrderableProductPort;
    private final LoadBuyerServiceFeePolicyPort loadBuyerServiceFeePolicyPort;

    @Value("${order.reservation.ttl-minutes:10}")
    private int ttlMinutes;

    @Override
    public Order placeItem(PlaceOrderItemCommand command) {
        if (command.salesChannel() == SalesChannel.STORE) {
            return placeStoreItem(command);
        }
        return placeLiveItem(command);
    }

    /**
     * LIVE: appends to the buyer's open order of this live (one order per buyer and live), whose
     * seller is the live's seller set by the {@code live} module.
     */
    private Order placeLiveItem(PlaceOrderItemCommand command) {
        var order = loadOrderPort.loadActiveByBuyerAndLive(command.buyerId(), command.liveSessionId())
                .map(existing -> requireSameSeller(existing, command.sellerId()))
                .orElseGet(() -> openLiveOrder(command));

        reserveAndAdd(order, command, command.productName(), command.unitPrice(), command.currency());
        return saveOrderPort.save(order);
    }

    /**
     * STORE: the product, its store, name, price and currency come from the catalog and the seller
     * from the store owner — never from the buyer. Always a fresh order, like a cart checkout.
     */
    private Order placeStoreItem(PlaceOrderItemCommand command) {
        var product = loadOrderableProductPort.findOrderable(command.productId(), command.variantId())
                .orElseThrow(() -> reject(command, "PRODUCT_NOT_FOUND",
                        new ProductNotAvailableException(command.productId(), command.variantId())));
        requireSellableFromStore(command, product);

        var sellerId = loadStoreSellerPort.findSellerIdOfOpenStore(product.storeId())
                .orElseThrow(() -> reject(command, "STORE_NOT_OPEN", new StoreNotOpenException(product.storeId())));

        var order = Order.openForStore(command.buyerId(), sellerId, product.storeId(), product.currency(),
                loadBuyerServiceFeePolicyPort.loadBuyerServiceFeePolicy());
        reserveAndAdd(order, command, product.name(), product.unitPrice(), product.currency());
        return saveOrderPort.save(order);
    }

    private static void requireSellableFromStore(PlaceOrderItemCommand command, OrderableProduct product) {
        if (!product.active() || product.paused()) {
            throw reject(command, product.active() ? "PRODUCT_PAUSED" : "PRODUCT_INACTIVE",
                    new ProductNotAvailableException(command.productId(), command.variantId()));
        }
        if (product.exclusiveToActiveLive()) {
            throw reject(command, "LIVE_EXCLUSIVE", new ProductLiveExclusiveException(command.productId()));
        }
    }

    private static <E extends RuntimeException> E reject(PlaceOrderItemCommand command, String reason, E error) {
        log.warn("Store order item rejected: reason={} buyerId={} productId={} variantId={}",
                reason, command.buyerId(), command.productId(), command.variantId());
        return error;
    }

    private void reserveAndAdd(Order order, PlaceOrderItemCommand command, String productName,
                               BigDecimal unitPrice, String currency) {
        if (command.variantId() != null) {
            stockReservationPort.reserve(new StockReservationPort.ReserveStockCommand(
                    command.variantId(), command.quantity()));
        }

        order.addItem(
                command.productId(),
                command.variantId(),
                productName,
                unitPrice,
                currency,
                command.quantity(),
                ttlMinutes,
                command.itemType());
    }

    private static Order requireSameSeller(Order existing, UUID sellerId) {
        if (!existing.getSellerId().equals(sellerId)) {
            throw new OrderSellerMismatchException(existing.getId());
        }
        return existing;
    }

    private Order openLiveOrder(PlaceOrderItemCommand command) {
        // Legacy attribution: readers still keyed on store_id (analytics, reviews) see live
        // orders under the seller's store until they move to seller_id.
        var sellerStoreId = loadStoreIdPort.findStoreIdByUserId(command.sellerId()).orElse(null);
        return Order.openForLive(command.buyerId(), command.sellerId(), command.liveSessionId(), sellerStoreId,
                command.currency());
    }
}
