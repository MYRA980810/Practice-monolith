package com.livecomerce.order.application;

import com.livecomerce.order.application.port.out.LoadLiveProductImagePort;
import com.livecomerce.order.application.port.out.SearchOrdersPort;
import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListOrdersServiceTest {

    @Mock SearchOrdersPort searchOrdersPort;
    @Mock LoadLiveProductImagePort loadLiveProductImagePort;

    @InjectMocks ListOrdersService service;

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final UUID STORE_ID  = UUID.randomUUID();

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private static Order liveOrder(UUID liveId, UUID productId) {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, liveId, STORE_ID, "MXN");
        order.addItem(productId, UUID.randomUUID(), "Live product", new BigDecimal("100"), "MXN", 1, 10, OrderItemType.PRODUCT);
        return order;
    }

    private static Order storeOrder(UUID productId) {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(productId, UUID.randomUUID(), "Store product", new BigDecimal("50"), "MXN", 1, 10, OrderItemType.PRODUCT);
        return order;
    }

    @Test
    void sellerOrders_areSearchedByTheGivenSeller_newestFirst_ignoringTheClientSort() {
        var filter = new OrderListFilter(SalesChannel.STORE, Set.of(OrderStatus.PAID), null, null);
        var clientPageable = PageRequest.of(2, 10, Sort.by("total"));
        var expected = PageRequest.of(2, 10, NEWEST_FIRST);
        when(searchOrdersPort.searchBySeller(SELLER_ID, filter, expected)).thenReturn(Page.empty(expected));

        var result = service.listSellerOrders(SELLER_ID, filter, clientPageable);

        assertThat(result.orders()).isEmpty();
        verify(searchOrdersPort).searchBySeller(SELLER_ID, filter, expected);
        verify(searchOrdersPort, never()).searchByBuyer(any(), any(), any());
    }

    @Test
    void buyerOrders_areSearchedByTheGivenBuyer_newestFirst() {
        var filter = new OrderListFilter(null, Set.of(OrderStatus.SHIPPED), null, null);
        var expected = PageRequest.of(0, 20, NEWEST_FIRST);
        when(searchOrdersPort.searchByBuyer(BUYER_ID, filter, expected)).thenReturn(Page.empty(expected));

        service.listBuyerOrders(BUYER_ID, filter, PageRequest.of(0, 20));

        verify(searchOrdersPort).searchByBuyer(BUYER_ID, filter, expected);
        verify(searchOrdersPort, never()).searchBySeller(any(), any(), any());
    }

    @Test
    void unpagedRequest_fallsBackToTheFirstDefaultPage() {
        var filter = OrderListFilter.none();
        var expected = PageRequest.of(0, 20, NEWEST_FIRST);
        when(searchOrdersPort.searchByBuyer(BUYER_ID, filter, expected)).thenReturn(Page.empty(expected));

        service.listBuyerOrders(BUYER_ID, filter, Pageable.unpaged());

        verify(searchOrdersPort).searchByBuyer(BUYER_ID, filter, expected);
    }

    @Test
    void liveItemImages_areLoadedInOneBatchForEveryLiveOnThePage() {
        var liveA = UUID.randomUUID();
        var liveB = UUID.randomUUID();
        var productA = UUID.randomUUID();
        var productB = UUID.randomUUID();
        var storeProduct = UUID.randomUUID();
        var orderA = liveOrder(liveA, productA);
        var orderB = liveOrder(liveB, productB);
        var store  = storeOrder(storeProduct);
        var pageable = PageRequest.of(0, 20, NEWEST_FIRST);
        var filter = OrderListFilter.none();
        when(searchOrdersPort.searchBySeller(SELLER_ID, filter, pageable))
                .thenReturn(new PageImpl<>(List.of(orderA, orderB, store), pageable, 3));
        when(loadLiveProductImagePort.findImageUrlsByLive(Set.of(liveA, liveB), Set.of(productA, productB)))
                .thenReturn(Map.of(
                        liveA, Map.of(productA, "https://cdn.test/a.jpg"),
                        liveB, Map.of(productB, "https://cdn.test/b.jpg")));

        var result = service.listSellerOrders(SELLER_ID, filter, pageable);

        assertThat(result.orders().getContent()).containsExactly(orderA, orderB, store);
        assertThat(result.imageUrlsFor(orderA)).containsEntry(productA, "https://cdn.test/a.jpg");
        assertThat(result.imageUrlsFor(orderB)).containsEntry(productB, "https://cdn.test/b.jpg");
        // STORE orders have no live_products image: their items keep a null imageUrl.
        assertThat(result.imageUrlsFor(store)).isEmpty();
        verify(loadLiveProductImagePort).findImageUrlsByLive(Set.of(liveA, liveB), Set.of(productA, productB));
    }

    @Test
    void failingImageLookup_stillReturnsThePage_withoutImages() {
        var liveId = UUID.randomUUID();
        var productId = UUID.randomUUID();
        var order = liveOrder(liveId, productId);
        var pageable = PageRequest.of(0, 20, NEWEST_FIRST);
        var filter = OrderListFilter.none();
        when(searchOrdersPort.searchBySeller(SELLER_ID, filter, pageable))
                .thenReturn(new PageImpl<>(List.of(order), pageable, 1));
        when(loadLiveProductImagePort.findImageUrlsByLive(anyCollection(), anyCollection()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));

        var result = service.listSellerOrders(SELLER_ID, filter, pageable);

        assertThat(result.orders().getContent()).containsExactly(order);
        assertThat(result.imageUrlsFor(order)).isEmpty();
    }

    @Test
    void pageWithoutLiveOrders_loadsNoImages() {
        var pageable = PageRequest.of(0, 20, NEWEST_FIRST);
        var filter = OrderListFilter.none();
        var store = storeOrder(UUID.randomUUID());
        when(searchOrdersPort.searchByBuyer(BUYER_ID, filter, pageable))
                .thenReturn(new PageImpl<>(List.of(store), pageable, 1));

        var result = service.listBuyerOrders(BUYER_ID, filter, pageable);

        assertThat(result.orders().getContent()).containsExactly(store);
        assertThat(result.imageUrlsFor(store)).isEmpty();
        verify(loadLiveProductImagePort, never()).findImageUrlsByLive(anyCollection(), anyCollection());
    }

    @Test
    void sellerResult_onlyContainsWhatThePortReturnedForThatSeller() {
        var pageable = PageRequest.of(0, 20, NEWEST_FIRST);
        var filter = OrderListFilter.none();
        var otherSeller = UUID.randomUUID();
        when(searchOrdersPort.searchBySeller(SELLER_ID, filter, pageable)).thenReturn(Page.empty(pageable));

        var result = service.listSellerOrders(SELLER_ID, filter, pageable);

        assertThat(result.orders()).isEmpty();
        verify(searchOrdersPort, never()).searchBySeller(org.mockito.ArgumentMatchers.eq(otherSeller), any(), any());
    }
}
