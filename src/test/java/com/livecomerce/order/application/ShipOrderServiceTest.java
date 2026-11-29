package com.livecomerce.order.application;

import com.livecomerce.order.application.port.in.ShipOrderUseCase.ShipOrderCommand;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShipOrderServiceTest {

    @Mock LoadOrderPort loadOrderPort;
    @Mock SaveOrderPort saveOrderPort;

    @InjectMocks ShipOrderService service;

    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();

    @SuppressWarnings("null")
    private static Order orderInStatus(OrderStatus status) {
        // Live order of a store-less seller: ownership must not depend on a store.
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, null, "MXN");
        ReflectionTestUtils.setField(order, "status", status);
        return order;
    }

    @Test
    void ship_byTheOrdersSeller_marksItShipped() {
        var order = orderInStatus(OrderStatus.PAID);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var shipped = service.ship(new ShipOrderCommand(order.getId(), SELLER_ID, "MX123"));

        assertThat(shipped.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(shipped.getTrackingNumber()).isEqualTo("MX123");
    }

    @Test
    void ship_byAnotherSeller_isRejectedAndNothingIsSaved() {
        var order = orderInStatus(OrderStatus.PAID);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.ship(new ShipOrderCommand(order.getId(), UUID.randomUUID(), "MX123")))
                .isInstanceOf(OrderNotOwnedBySellerException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        verify(saveOrderPort, never()).save(any());
    }

    @Test
    void ship_byAnotherSeller_isRejectedBeforeRevealingTheOrderState() {
        var order = orderInStatus(OrderStatus.OPEN);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.ship(new ShipOrderCommand(order.getId(), UUID.randomUUID(), "MX123")))
                .isInstanceOf(OrderNotOwnedBySellerException.class);
    }

    @Test
    void ship_byTheBuyer_isRejected() {
        var order = orderInStatus(OrderStatus.PAID);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.ship(new ShipOrderCommand(order.getId(), BUYER_ID, "MX123")))
                .isInstanceOf(OrderNotOwnedBySellerException.class);
    }

    @Test
    void ship_unknownOrder_throwsNotFound() {
        var orderId = UUID.randomUUID();
        when(loadOrderPort.loadById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ship(new ShipOrderCommand(orderId, SELLER_ID, "MX123")))
                .isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    void ship_ownOrderNotPaid_throwsInvalidState() {
        var order = orderInStatus(OrderStatus.OPEN);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.ship(new ShipOrderCommand(order.getId(), SELLER_ID, "MX123")))
                .isInstanceOf(InvalidOrderStateException.class);
        verify(saveOrderPort, never()).save(any());
    }

    @Test
    void notOwnedBySeller_isA403LikeEveryOtherOwnershipCheck() {
        var e = new OrderNotOwnedBySellerException(UUID.randomUUID(), UUID.randomUUID());
        assertThat(e.getStatus().value()).isEqualTo(403);
        assertThat(e.getType().toString()).isEqualTo("https://livecomerce.com/errors/order-not-owned-by-seller");
    }
}
