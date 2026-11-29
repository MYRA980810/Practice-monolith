package com.livecomerce.order.application;

import com.livecomerce.order.LoadStoreSellerPort;
import com.livecomerce.order.application.port.in.PlaceOrderItemUseCase.PlaceOrderItemCommand;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.application.port.out.LoadStoreIdPort;
import com.livecomerce.order.application.port.out.SaveOrderPort;
import com.livecomerce.order.StockReservationPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemStatus;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlaceOrderItemServiceTest {

    @Mock LoadOrderPort loadOrderPort;
    @Mock SaveOrderPort saveOrderPort;
    @Mock StockReservationPort stockReservationPort;
    @Mock LoadStoreSellerPort loadStoreSellerPort;
    @Mock LoadStoreIdPort loadStoreIdPort;

    @InjectMocks PlaceOrderItemService service;

    private static final UUID BUYER_ID    = UUID.randomUUID();
    private static final UUID SELLER_ID   = UUID.randomUUID();
    private static final UUID STORE_ID    = UUID.randomUUID();
    private static final UUID LIVE_ID     = UUID.randomUUID();
    private static final UUID PRODUCT_ID  = UUID.randomUUID();
    private static final UUID VARIANT_ID  = UUID.randomUUID();

    private static final PlaceOrderItemCommand LIVE_COMMAND = PlaceOrderItemCommand.forLive(
            BUYER_ID, SELLER_ID, LIVE_ID, PRODUCT_ID, VARIANT_ID,
            "Playera Roja", new BigDecimal("199.00"), "MXN", 1, OrderItemType.PRODUCT
    );

    private static final PlaceOrderItemCommand STORE_COMMAND = PlaceOrderItemCommand.forStore(
            BUYER_ID, STORE_ID, null, PRODUCT_ID, VARIANT_ID,
            "Playera Roja", new BigDecimal("199.00"), "MXN", 1, OrderItemType.PRODUCT
    );

    @BeforeEach
    @SuppressWarnings("null")
    void setTtl() {
        ReflectionTestUtils.setField(service, "ttlMinutes", 10);
    }

    private Order existingLiveOrder() {
        return Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
    }

    @Test
    void placeItem_liveCommand_whenNoActiveOrder_opensLiveOrderOwnedByTheLiveSeller() {
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.empty());
        when(loadStoreIdPort.findStoreIdByUserId(SELLER_ID)).thenReturn(Optional.of(STORE_ID));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.placeItem(LIVE_COMMAND);

        var captor = ArgumentCaptor.forClass(Order.class);
        verify(saveOrderPort).save(captor.capture());
        var order = captor.getValue();
        assertThat(order.getBuyerId()).isEqualTo(BUYER_ID);
        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(order.getLiveSessionId()).isEqualTo(LIVE_ID);
        // Legacy attribution kept for store_id readers (analytics, reviews, seller order access)
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
        verifyNoInteractions(loadStoreSellerPort);
    }

    @Test
    void placeItem_liveCommand_storeLessSeller_opensLiveOrderWithNullStoreId() {
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.empty());
        when(loadStoreIdPort.findStoreIdByUserId(SELLER_ID)).thenReturn(Optional.empty());
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.placeItem(LIVE_COMMAND);

        var captor = ArgumentCaptor.forClass(Order.class);
        verify(saveOrderPort).save(captor.capture());
        assertThat(captor.getValue().getSellerId()).isEqualTo(SELLER_ID);
        assertThat(captor.getValue().getSalesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(captor.getValue().getStoreId()).isNull();
    }

    @Test
    void placeItem_storeCommand_resolvesSellerFromTheStoreOwner() {
        when(loadStoreSellerPort.findSellerIdByStoreId(STORE_ID)).thenReturn(Optional.of(SELLER_ID));
        when(saveOrderPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.placeItem(STORE_COMMAND);

        var captor = ArgumentCaptor.forClass(Order.class);
        verify(saveOrderPort).save(captor.capture());
        var order = captor.getValue();
        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
    }

    @Test
    void placeItem_storeCommand_unknownStore_throwsStoreNotFoundAndReservesNothing() {
        when(loadStoreSellerPort.findSellerIdByStoreId(STORE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.placeItem(STORE_COMMAND))
                .isInstanceOf(StoreNotFoundException.class);
        verifyNoInteractions(stockReservationPort);
        verify(saveOrderPort, never()).save(any());
    }

    @Test
    void placeItem_activeOrderOfAnotherSeller_isRejectedBeforeReservingStock() {
        var otherSellersOrder = Order.openForLive(BUYER_ID, UUID.randomUUID(), LIVE_ID, null, "MXN");
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(otherSellersOrder));

        assertThatThrownBy(() -> service.placeItem(LIVE_COMMAND))
                .isInstanceOf(OrderSellerMismatchException.class);
        verifyNoInteractions(stockReservationPort);
        verify(saveOrderPort, never()).save(any());
    }

    @Test
    void storeCommand_neverAcceptsASellerFromTheCaller() {
        assertThat(STORE_COMMAND.sellerId()).isNull();
        assertThatThrownBy(() -> new PlaceOrderItemCommand(
                BUYER_ID, SalesChannel.STORE, SELLER_ID, STORE_ID, null, PRODUCT_ID, VARIANT_ID,
                "Playera", new BigDecimal("1.00"), "MXN", 1, OrderItemType.PRODUCT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void liveCommand_requiresTheLiveSeller() {
        assertThatThrownBy(() -> PlaceOrderItemCommand.forLive(
                BUYER_ID, null, LIVE_ID, PRODUCT_ID, VARIANT_ID,
                "Playera", new BigDecimal("1.00"), "MXN", 1, OrderItemType.PRODUCT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void placeItem_whenActiveOrderExists_addsItemToExistingOrder() {
        var existing = existingLiveOrder();
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(existing));
        when(saveOrderPort.save(any())).thenReturn(existing);

        service.placeItem(LIVE_COMMAND);

        var captor = ArgumentCaptor.forClass(Order.class);
        verify(saveOrderPort).save(captor.capture());
        assertThat(captor.getValue().getItems()).hasSize(1);
        assertThat(captor.getValue().getItems().getFirst().getProductId()).isEqualTo(PRODUCT_ID);
    }

    @Test
    void placeItem_newItem_hasReservedStatusWithTtl() {
        var existing = existingLiveOrder();
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(existing));
        when(saveOrderPort.save(any())).thenReturn(existing);

        service.placeItem(LIVE_COMMAND);

        var captor = ArgumentCaptor.forClass(Order.class);
        verify(saveOrderPort).save(captor.capture());
        var item = captor.getValue().getItems().getFirst();
        assertThat(item.getStatus()).isEqualTo(OrderItemStatus.RESERVED);
        assertThat(item.getReservedUntil()).isNotNull();
    }

    @Test
    void placeItem_withProductTypeAndVariantId_callsStockReservation() {
        var existing = existingLiveOrder();
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(existing));
        when(saveOrderPort.save(any())).thenReturn(existing);

        service.placeItem(LIVE_COMMAND);

        verify(stockReservationPort).reserve(any());
    }

    @Test
    void placeItem_withHotProductTypeAndNullVariantId_doesNotCallStockReservation() {
        var hotProductCommand = PlaceOrderItemCommand.forLive(
                BUYER_ID, SELLER_ID, LIVE_ID, null, null,
                "Producto caliente", new BigDecimal("300.00"), "MXN", 1, OrderItemType.HOT_PRODUCT
        );
        var existing = existingLiveOrder();
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(existing));
        when(saveOrderPort.save(any())).thenReturn(existing);

        service.placeItem(hotProductCommand);

        verify(stockReservationPort, never()).reserve(any());
    }

    @Test
    void placeItem_withShippingTypeAndNullVariantId_doesNotCallStockReservation() {
        var shippingCommand = PlaceOrderItemCommand.forLive(
                BUYER_ID, SELLER_ID, LIVE_ID, null, null,
                "Envio express", new BigDecimal("99.00"), "MXN", 1, OrderItemType.SHIPPING
        );
        var existing = existingLiveOrder();
        when(loadOrderPort.loadActiveByBuyerAndLive(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(existing));
        when(saveOrderPort.save(any())).thenReturn(existing);

        service.placeItem(shippingCommand);

        verify(stockReservationPort, never()).reserve(any());
    }
}
