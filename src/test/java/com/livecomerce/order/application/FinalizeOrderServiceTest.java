package com.livecomerce.order.application;

import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.application.port.in.FinalizeOrderUseCase.FinalizeOrderCommand;
import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.domain.CommissionScheduleFixtures;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderFinalizedEvent;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FinalizeOrderServiceTest {

    @Mock LoadOrderPort loadOrderPort;
    @Mock SaveOrderPort saveOrderPort;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock LoadSellerGmvPort loadSellerGmvPort;
    @Mock LoadCommissionSchedulePort loadCommissionSchedulePort;

    @InjectMocks FinalizeOrderService service;

    @BeforeEach
    void noPriorSales() {
        lenient().when(loadCommissionSchedulePort.loadCommissionSchedule())
                .thenReturn(CommissionScheduleFixtures.approved());
        lenient().when(loadSellerGmvPort.sumPaidGmv(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);
    }

    private static final UUID BUYER_ID = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID LIVE_ID  = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();

    private Order buildOpenOrderWithPaidItem() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Producto", new BigDecimal("100"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(order.getItems().getFirst().getId());
        return order;
    }

    private Order buildOpenOrderWithOnlyReservedItems() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Producto", new BigDecimal("100"), "MXN", 1, 10, OrderItemType.PRODUCT);
        return order;
    }

    @Test
    void finalize_withPaidItems_transitionsToPending() {
        var order = buildOpenOrderWithPaidItem();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var command = new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123, CDMX");
        var result = service.finalizeOrder(command);

        assertThat(result.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(result.getShippingAddress()).isEqualTo("Calle 123, CDMX");
    }

    @Test
    void finalize_withOnlyReservedItems_transitionsToCancelled() {
        var order = buildOpenOrderWithOnlyReservedItems();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));

        assertThat(result.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @SuppressWarnings("null") // Mockito capture() is @Nullable; publishEvent takes @NonNull — false positive
    void finalize_publishesOrderFinalizedEvent() {
        var order = buildOpenOrderWithPaidItem();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));

        var captor = ArgumentCaptor.forClass(OrderFinalizedEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().buyerId()).isEqualTo(BUYER_ID);
        assertThat(captor.getValue().storeId()).isEqualTo(STORE_ID);
        assertThat(captor.getValue().sellerId()).isEqualTo(SELLER_ID);
        assertThat(captor.getValue().salesChannel()).isEqualTo(SalesChannel.LIVE);
    }

    @Test
    void finalize_whenOrderNotFound_throwsOrderNotFoundException() {
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "x")))
                .isInstanceOf(OrderNotFoundException.class);

        verify(saveOrderPort, never()).save(any());
    }

    @Test
    void finalize_whenBuyerMismatch_throwsOrderNotOwnedByBuyer() {
        var order = buildOpenOrderWithPaidItem();
        var otherBuyer = UUID.randomUUID();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, otherBuyer, "x")))
                .isInstanceOf(OrderNotOwnedByBuyerException.class);
    }

    @Test
    void finalize_whenOrderNotOpen_throwsInvalidOrderState() {
        var order = buildOpenOrderWithPaidItem();
        order.finalizeWith("alguna dirección");
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "x")))
                .isInstanceOf(InvalidOrderStateException.class);
    }

    // --- commission frozen when the order becomes PAID ---

    @Test
    void finalize_toPaid_freezesTheCommissionFromTheSellersChannelGmv_excludingThisOrder() {
        var order = buildOpenOrderWithPaidItem(); // LIVE, subtotal 100
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // 45,000 in 90 days -> 15,000/month -> LIVE 5%
        when(loadSellerGmvPort.sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.LIVE), any(), eq(order.getId())))
                .thenReturn(new BigDecimal("45000.00"));

        var before = OffsetDateTime.now();
        var result = service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));

        assertThat(result.getCommissionRate()).isEqualByComparingTo("0.05");
        assertThat(result.getCommissionAmount()).isEqualByComparingTo("5.00");

        var since = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(loadSellerGmvPort).sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.LIVE), since.capture(), eq(order.getId()));
        assertThat(since.getValue()).isBetween(before.minusDays(90).minusSeconds(5), OffsetDateTime.now().minusDays(90));
    }

    @Test
    void finalize_storeOrder_usesTheStoreCurve() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var item = order.addItem(UUID.randomUUID(), null, "Producto", new BigDecimal("200.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));

        verify(loadSellerGmvPort).sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.STORE), any(), eq(order.getId()));
        assertThat(result.getCommissionRate()).isEqualByComparingTo("0.075");
        // 200.00 x 7.5%: the buyer's 2.00 service fee is not part of the commission base
        assertThat(result.getCommissionAmount()).isEqualByComparingTo("15.00");
        assertThat(result.total()).isEqualByComparingTo("202.00");
    }

    @Test
    void finalize_toCancelled_freezesNoCommission() {
        var order = buildOpenOrderWithOnlyReservedItems();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));

        assertThat(result.getCommissionRate()).isNull();
        assertThat(result.getCommissionAmount()).isNull();
        verifyNoInteractions(loadSellerGmvPort);
    }

    @Test
    void finalize_replayedOnAnAlreadyPaidOrder_neverRecomputesTheCommission() {
        var order = buildOpenOrderWithPaidItem();
        when(loadOrderPort.loadById(ORDER_ID)).thenReturn(Optional.of(order));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123"));
        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.08");

        // The seller's history changes, then the same finalize arrives again.
        lenient().when(loadSellerGmvPort.sumPaidGmv(any(), any(), any(), any())).thenReturn(new BigDecimal("900000"));
        assertThatThrownBy(() -> service.finalizeOrder(new FinalizeOrderCommand(ORDER_ID, BUYER_ID, "Calle 123")))
                .isInstanceOf(InvalidOrderStateException.class);

        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.08");
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("8.00");
        verify(saveOrderPort, times(1)).save(any());
    }
}
