package com.livecomerce.live.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import com.livecomerce.live.ProfileCompletionPort;
import com.livecomerce.live.application.port.in.BuyLiveProductUseCase;
import com.livecomerce.live.application.port.out.AtomicLiveProductStockPort;
import com.livecomerce.live.application.port.out.LiveRoomEventPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.LoadLiveProductPort;
import com.livecomerce.live.application.port.out.RoomEvent;
import com.livecomerce.live.domain.*;
import com.livecomerce.order.LivePurchasePort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
@Transactional
public class BuyLiveProductService implements BuyLiveProductUseCase {

    private final LoadLiveProductPort        loadLiveProductPort;
    private final LoadLivePort               loadLivePort;
    private final AtomicLiveProductStockPort atomicStockPort;
    private final LivePurchasePort           livePurchasePort;
    private final LiveRoomEventPort          liveRoomEventPort;
    private final ProfileCompletionPort      profileCompletionPort;
    private final ApplicationEventPublisher  eventPublisher;

    @Override
    public Order buyLiveProduct(BuyLiveProductCommand command) {
        var lp   = loadLiveProductPort.loadById(command.liveProductId())
                .orElseThrow(() -> new LiveProductNotFoundException(command.liveProductId()));
        var live = loadLivePort.loadById(lp.getLive().getId())
                .orElseThrow(() -> new LiveNotFoundException(lp.getLive().getId()));

        if (live.getStatus() != LiveStatus.LIVE) {
            throw new IllegalStateException(
                    "Cannot buy product: live session is not LIVE, status=" + live.getStatus());
        }

        if (!profileCompletionPort.isProfileComplete(command.buyerId())) {
            throw new ProfileIncompleteException(command.buyerId());
        }

        var updated = atomicStockPort.atomicIncrementStockSold(lp.getId(), command.quantity());
        if (updated.isEmpty()) {
            throw new LiveProductOutOfStockException(lp.getId());
        }

        var itemType = lp.isHot() ? OrderItemType.HOT_PRODUCT : OrderItemType.PRODUCT;

        try {
            // The order's seller is the live's seller, taken from the live itself — never the request.
            var order = livePurchasePort.placeItem(new LivePurchasePort.LivePurchaseCommand(
                    command.buyerId(),
                    live.getSellerId(),
                    live.getId(),
                    lp.getProductId(),
                    lp.getVariantId(),
                    lp.getProductNameSnapshot(),
                    lp.getPriceSnapshot(),
                    lp.getCurrencySnapshot(),
                    command.quantity(),
                    itemType));

            int stockRemaining = Math.max(0, lp.getStockAllocated() - (lp.getStockSold() + command.quantity()));
            liveRoomEventPort.publish(live, new RoomEvent.StockUpdate(lp.getId(), stockRemaining));

            // Inside the transaction: the seller's notification is created only if the purchase commits.
            eventPublisher.publishEvent(new LiveOrderConfirmedEvent(
                    order.getId(),
                    live.getId(),
                    live.getSellerId(),
                    lp.getId(),
                    lp.getProductNameSnapshot(),
                    command.quantity(),
                    lp.getPriceSnapshot().multiply(BigDecimal.valueOf(command.quantity())),
                    lp.getCurrencySnapshot()));

            return order;
        } catch (LiveProductOutOfStockException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            atomicStockPort.decrementStockSold(lp.getId(), command.quantity());
            throw e;
        }
    }
}
