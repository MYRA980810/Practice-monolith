package com.livecomerce.order.application;

import com.livecomerce.order.application.port.in.FinalizeOrderUseCase;
import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.domain.CommissionSchedule;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.OrderItemReleasedEvent;
import com.livecomerce.order.domain.OrderFinalizedEvent;
import com.livecomerce.order.domain.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/**
 * Closes an OPEN order: PAID if anything was paid, else CANCELLED. This is the only transition to
 * PAID, so it is where the commission is frozen. It runs once per order: a replayed finalize finds
 * the order no longer OPEN and is rejected before anything is recomputed, and
 * {@link Order#freezeCommission} itself never overwrites a frozen commission.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FinalizeOrderService implements FinalizeOrderUseCase {

    private final LoadOrderPort loadOrderPort;
    private final SaveOrderPort saveOrderPort;
    private final ApplicationEventPublisher eventPublisher;
    private final LoadSellerGmvPort loadSellerGmvPort;
    private final LoadCommissionSchedulePort loadCommissionSchedulePort;

    @Override
    public Order finalizeOrder(FinalizeOrderCommand command) {
        var order = loadOrderPort.loadById(command.orderId())
                .orElseThrow(() -> new OrderNotFoundException(command.orderId()));

        if (!order.getBuyerId().equals(command.buyerId())) {
            throw new OrderNotOwnedByBuyerException(command.orderId(), command.buyerId());
        }

        if (order.getStatus() != OrderStatus.OPEN) {
            throw new InvalidOrderStateException(command.orderId(), order.getStatus(), "finalize");
        }

        var expired = order.finalizeWith(command.shippingAddress());
        if (order.getStatus() == OrderStatus.PAID) {
            freezeCommission(order);
        }
        var saved = saveOrderPort.save(order);

        expired.forEach(item -> eventPublisher.publishEvent(
                new OrderItemReleasedEvent(saved.getId(), item.getId(), item.getProductId(), item.getVariantId(), item.getQuantity())));

        eventPublisher.publishEvent(
                new OrderFinalizedEvent(saved.getId(), saved.getBuyerId(), saved.getStoreId(),
                        saved.getSellerId(), saved.getSalesChannel(), saved.getStatus()));

        return saved;
    }

    /**
     * The tier comes from the seller's history in this order's channel BEFORE this sale: the order
     * being paid is excluded from its own GMV.
     */
    private void freezeCommission(Order order) {
        var since = OffsetDateTime.now().minusDays(CommissionSchedule.GMV_WINDOW_DAYS);
        var gmv = loadSellerGmvPort.sumPaidGmv(order.getSellerId(), order.getSalesChannel(), since, order.getId());
        var rate = loadCommissionSchedulePort.loadCommissionSchedule().rateFor(order.getSalesChannel(), CommissionSchedule.monthlyAverage(gmv));
        order.freezeCommission(rate);
    }
}
