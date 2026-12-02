package com.livecomerce.review.application;

import com.livecomerce.review.application.port.out.LoadBuyerNamesPort;
import com.livecomerce.review.application.port.out.LoadStoreOwnerPort;
import com.livecomerce.review.application.PurchaseOriginResolver.PurchaseOrigin;
import com.livecomerce.review.application.port.out.ReviewPersistencePort;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.review.domain.Review;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListSellerReviewsServiceTest {

    @Mock ReviewPersistencePort reviewPersistencePort;
    @Mock LoadBuyerNamesPort loadBuyerNamesPort;
    @Mock LoadStoreOwnerPort loadStoreOwnerPort;
    @Mock PurchaseOriginResolver purchaseOriginResolver;

    ListSellerReviewsService service;

    @BeforeEach
    void setUp() {
        service = new ListSellerReviewsService(reviewPersistencePort, loadBuyerNamesPort, loadStoreOwnerPort,
                purchaseOriginResolver, TransactionOperations.withoutTransaction());
    }

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID BUYER_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();

    private static Review buildReview(UUID storeId, boolean anonymous) {
        return Review.create(ORDER_ID, SELLER_ID, storeId, BUYER_ID, 5, 5, 5, 5, "Excelente", anonymous);
    }

    @Test
    void listBySeller_whenNotAnonymous_showsResolvedBuyerName() {
        var page = new PageImpl<>(List.of(buildReview(STORE_ID, false)));
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(page);
        when(loadBuyerNamesPort.loadNames(Set.of(BUYER_ID))).thenReturn(Map.of(BUYER_ID, "Ana López"));

        var result = service.listBySeller(SELLER_ID, PageRequest.of(0, 20));

        var view = result.getContent().getFirst();
        assertThat(view.buyerDisplayName()).isEqualTo("Ana López");
        assertThat(view.sellerId()).isEqualTo(SELLER_ID);
        assertThat(view.storeId()).isEqualTo(STORE_ID);
    }

    @Test
    void listBySeller_whenAnonymous_masksBuyerNameAndSkipsLookup() {
        var page = new PageImpl<>(List.of(buildReview(null, true)));
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(page);

        var result = service.listBySeller(SELLER_ID, PageRequest.of(0, 20));

        assertThat(result.getContent().getFirst().buyerDisplayName()).isEqualTo("Comprador verificado");
        assertThat(result.getContent().getFirst().storeId()).isNull();
        verify(loadBuyerNamesPort, never()).loadNames(any());
    }

    @Test
    void listByStore_returnsTheStoreOwnersSellerReviews_includingThoseWithoutStore() {
        when(loadStoreOwnerPort.loadOwnerId(STORE_ID)).thenReturn(Optional.of(SELLER_ID));
        var page = new PageImpl<>(List.of(buildReview(null, true)));
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(page);

        var result = service.listByStore(STORE_ID, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().getFirst().sellerId()).isEqualTo(SELLER_ID);
    }

    @Test
    void listByStore_whenStoreIsUnknown_returnsAnEmptyPageWithoutQueryingReviews() {
        when(loadStoreOwnerPort.loadOwnerId(STORE_ID)).thenReturn(Optional.empty());
        var pageable = PageRequest.of(0, 20);

        var result = service.listByStore(STORE_ID, pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getPageable()).isEqualTo(pageable);
        verify(reviewPersistencePort, never()).findBySellerId(any(), any());
    }

    @Test
    void listBySeller_exposesOverallRatingAndWhereTheOrderWasBought() {
        var review = Review.create(ORDER_ID, SELLER_ID, null, BUYER_ID, 4, 3, 3, 3, null, true);
        var page = new PageImpl<>(List.of(review));
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(page);
        when(purchaseOriginResolver.resolve(List.of(ORDER_ID)))
                .thenReturn(Map.of(ORDER_ID, new PurchaseOrigin(SalesChannel.LIVE, "Spring drop")));

        var view = service.listBySeller(SELLER_ID, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(view.overallRating()).isEqualTo(new BigDecimal("3.5"));
        assertThat(view.salesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(view.purchasedInLiveTitle()).isEqualTo("Spring drop");
    }

    @Test
    void listBySeller_storePurchase_hasNoLiveTitle() {
        var review = buildReview(STORE_ID, true);
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(new PageImpl<>(List.of(review)));
        when(purchaseOriginResolver.resolve(List.of(ORDER_ID)))
                .thenReturn(Map.of(ORDER_ID, new PurchaseOrigin(SalesChannel.STORE, null)));

        var view = service.listBySeller(SELLER_ID, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(view.salesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(view.purchasedInLiveTitle()).isNull();
    }

    @Test
    void listBySeller_whenOriginsAreUnavailable_stillReturnsThePageWithNullOrigins() {
        var review = buildReview(STORE_ID, true);
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(new PageImpl<>(List.of(review)));
        when(purchaseOriginResolver.resolve(List.of(ORDER_ID))).thenReturn(Map.of()); // the resolver degraded

        var view = service.listBySeller(SELLER_ID, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(view.salesChannel()).isNull();
        assertThat(view.purchasedInLiveTitle()).isNull();
        assertThat(view.overallRating()).isEqualTo(new BigDecimal("5.0"));
    }
}
