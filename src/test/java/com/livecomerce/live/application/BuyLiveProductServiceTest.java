package com.livecomerce.live.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import com.livecomerce.live.ProfileCompletionPort;
import com.livecomerce.live.application.port.in.BuyLiveProductUseCase.BuyLiveProductCommand;
import com.livecomerce.live.application.port.out.AtomicLiveProductStockPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.LoadLiveProductPort;
import com.livecomerce.live.application.port.out.LiveRoomEventPort;
import com.livecomerce.live.application.port.out.RoomEvent;
import com.livecomerce.live.domain.*;
import com.livecomerce.order.LivePurchasePort;
import com.livecomerce.order.LivePurchasePort.LivePurchaseCommand;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BuyLiveProductServiceTest {

    @Mock LoadLiveProductPort        loadLiveProductPort;
    @Mock LoadLivePort               loadLivePort;
    @Mock LivePurchasePort           livePurchasePort;
    @Mock AtomicLiveProductStockPort atomicStockPort;
    @Mock LiveRoomEventPort          liveRoomEventPort;
    @Mock ProfileCompletionPort      profileCompletionPort;
    @Mock ApplicationEventPublisher  eventPublisher;
    @InjectMocks BuyLiveProductService sut;

    private static final UUID SELLER_ID  = UUID.randomUUID();
    private static final UUID BUYER_ID   = UUID.randomUUID();
    private static final UUID PRODUCT_ID = UUID.randomUUID();
    private static final UUID VARIANT_ID = UUID.randomUUID();

    @Test
    void hasNoRealTimePeerMessagingDependency() {
        var constructors = BuyLiveProductService.class.getDeclaredConstructors();
        assertThat(constructors).hasSize(1);
        assertThat(constructors[0].getParameterTypes()).containsExactlyInAnyOrder(
                LoadLiveProductPort.class, LoadLivePort.class, AtomicLiveProductStockPort.class,
                LivePurchasePort.class, LiveRoomEventPort.class, ProfileCompletionPort.class,
                ApplicationEventPublisher.class);
    }

    @BeforeEach
    void setUp() {
        lenient().when(profileCompletionPort.isProfileComplete(any())).thenReturn(true);
    }

    private Live startedLive() {
        var live = Live.create(SELLER_ID, "Live", null, null, 60);
        live.start();
        return live;
    }

    @Test
    void buyLiveProduct_catalogProduct_callsPlaceItemWithProductType() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);
        var mockOrder = mock(Order.class);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 2)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenReturn(mockOrder);

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 2);
        var result = sut.buyLiveProduct(cmd);

        assertThat(result).isEqualTo(mockOrder);
        var captor = ArgumentCaptor.forClass(LivePurchaseCommand.class);
        verify(livePurchasePort).placeItem(captor.capture());
        assertThat(captor.getValue().itemType()).isEqualTo(OrderItemType.PRODUCT);
        assertThat(captor.getValue().quantity()).isEqualTo(2);
        assertThat(captor.getValue().buyerId()).isEqualTo(BUYER_ID);
        verify(liveRoomEventPort).publish(live, new RoomEvent.StockUpdate(lp.getId(), 8));
    }

    @Test
    void buyLiveProduct_placesTheOrderForTheLivesSeller_resolvedServerSide() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);
        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenReturn(mock(Order.class));

        sut.buyLiveProduct(new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1));

        var captor = ArgumentCaptor.forClass(LivePurchaseCommand.class);
        verify(livePurchasePort).placeItem(captor.capture());
        assertThat(captor.getValue().sellerId()).isEqualTo(SELLER_ID);
        assertThat(captor.getValue().liveSessionId()).isEqualTo(live.getId());
    }

    @Test
    void buyLiveProduct_publishesOrderConfirmed_forTheLivesSeller_withTheSnapshotTotal() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("199.00"), "MXN", 10);
        var orderId = UUID.randomUUID();
        var order = mock(Order.class);
        when(order.getId()).thenReturn(orderId);
        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 2)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenReturn(order);

        // The request's liveId is ignored: the event carries the live the product belongs to.
        sut.buyLiveProduct(new BuyLiveProductCommand(UUID.randomUUID(), lp.getId(), BUYER_ID, 2));

        var captor = ArgumentCaptor.forClass(LiveOrderConfirmedEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        var event = captor.getValue();
        assertThat(event.orderId()).isEqualTo(orderId);
        assertThat(event.liveId()).isEqualTo(live.getId());
        assertThat(event.sellerId()).isEqualTo(SELLER_ID);
        assertThat(event.liveProductId()).isEqualTo(lp.getId());
        assertThat(event.productName()).isEqualTo("Shirt");
        assertThat(event.quantity()).isEqualTo(2);
        assertThat(event.totalAmount()).isEqualByComparingTo("398.00");
        assertThat(event.currency()).isEqualTo("MXN");
    }

    @Test
    void buyLiveProduct_liveNotActive_publishesNoOrderConfirmed() {
        var live = Live.create(SELLER_ID, "Live", null, null, 60); // SCHEDULED
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);
        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));

        assertThatThrownBy(() -> sut.buyLiveProduct(new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1)))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void buyLiveProduct_outOfStock_publishesNoOrderConfirmed() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 1);
        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sut.buyLiveProduct(new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1)))
                .isInstanceOf(LiveProductOutOfStockException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void buyLiveProduct_placeItemFails_publishesNoOrderConfirmed() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);
        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenThrow(new RuntimeException("payment error"));

        assertThatThrownBy(() -> sut.buyLiveProduct(new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1)))
                .isInstanceOf(RuntimeException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void buyLiveProduct_hotProduct_callsPlaceItemWithHotProductType() {
        var live = startedLive();
        var lp = LiveProduct.forHotProduct(live, "Mystery Box", new BigDecimal("50"), "MXN", 5, null);
        var mockOrder = mock(Order.class);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenReturn(mockOrder);

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);
        sut.buyLiveProduct(cmd);

        var captor = ArgumentCaptor.forClass(LivePurchaseCommand.class);
        verify(livePurchasePort).placeItem(captor.capture());
        assertThat(captor.getValue().itemType()).isEqualTo(OrderItemType.HOT_PRODUCT);
    }

    @Test
    void buyLiveProduct_liveNotActive_throws() {
        var live = Live.create(SELLER_ID, "Live", null, null, 60); // SCHEDULED
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);

        assertThatThrownBy(() -> sut.buyLiveProduct(cmd))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void buyLiveProduct_atomicSqlReturnsEmpty_throwsOutOfStock() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 1);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.empty());

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);

        assertThatThrownBy(() -> sut.buyLiveProduct(cmd))
                .isInstanceOf(LiveProductOutOfStockException.class);
    }

    @Test
    void buyLiveProduct_placeItemFails_compensatesStock() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenThrow(new RuntimeException("payment error"));

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);

        assertThatThrownBy(() -> sut.buyLiveProduct(cmd))
                .isInstanceOf(RuntimeException.class);
        verify(atomicStockPort).decrementStockSold(lp.getId(), 1);
    }

    @Test
    void buyLiveProduct_stockUpdateNotDelivered_purchaseStillSucceeds() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);
        var mockOrder = mock(Order.class);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(atomicStockPort.atomicIncrementStockSold(lp.getId(), 1)).thenReturn(Optional.of(lp.getId()));
        when(livePurchasePort.placeItem(any())).thenReturn(mockOrder);
        when(liveRoomEventPort.publish(any(), any())).thenReturn(false);

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);
        var result = sut.buyLiveProduct(cmd);

        assertThat(result).isEqualTo(mockOrder);
    }

    @Test
    void buyLiveProduct_withIncompleteProfile_throwsProfileIncompleteException() {
        var live = startedLive();
        var lp = LiveProduct.forCatalogProduct(live, PRODUCT_ID, VARIANT_ID, "Shirt", new BigDecimal("99"), "MXN", 10);

        when(loadLiveProductPort.loadById(lp.getId())).thenReturn(Optional.of(lp));
        when(loadLivePort.loadById(live.getId())).thenReturn(Optional.of(live));
        when(profileCompletionPort.isProfileComplete(BUYER_ID)).thenReturn(false);

        var cmd = new BuyLiveProductCommand(live.getId(), lp.getId(), BUYER_ID, 1);

        assertThatThrownBy(() -> sut.buyLiveProduct(cmd))
                .isInstanceOf(ProfileIncompleteException.class);
        verify(atomicStockPort, never()).atomicIncrementStockSold(any(), anyInt());
    }
}
