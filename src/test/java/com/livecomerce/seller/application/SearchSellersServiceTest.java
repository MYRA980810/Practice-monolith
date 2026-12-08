package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.LoadSellerStorePort.SellerStore;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.query.SellerDirectoryCardView;
import com.livecomerce.seller.application.query.SellerDirectoryCardView.StoreRef;
import com.livecomerce.seller.application.query.SellerDirectoryEntry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SearchSellersServiceTest {

    private static final UUID LIVE_SELLER  = UUID.randomUUID();
    private static final UUID OTHER_SELLER = UUID.randomUUID();
    private static final UUID LIVE_ID      = UUID.randomUUID();
    private static final PageRequest PAGE  = PageRequest.of(0, 20);

    @Mock SellerDirectoryPort directoryPort;
    @Mock SellerFollowPort    followPort;
    @Mock LoadSellerStorePort storePort;

    SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    SearchSellersService service;

    @BeforeEach
    void setUp() {
        service = new SearchSellersService(directoryPort, followPort, storePort, meterRegistry);
    }

    private static Page<SellerDirectoryEntry> twoSellers() {
        return new PageImpl<>(List.of(
                new SellerDirectoryEntry(LIVE_SELLER, "Jane", "https://cdn/jane.png", LIVE_ID,
                        new BigDecimal("4.6667"), 3, OffsetDateTime.now()),
                new SellerDirectoryEntry(OTHER_SELLER, "Bob", null, null, null, 0, OffsetDateTime.now())),
                PAGE, 42);
    }

    @Test
    void search_buildsEachCard_withTheBatchLoadedFollowersAndStores() {
        when(directoryPort.search("", PAGE)).thenReturn(twoSellers());
        when(followPort.countFollowers(List.of(LIVE_SELLER, OTHER_SELLER))).thenReturn(Map.of(LIVE_SELLER, 120L));
        when(storePort.loadPublicStores(List.of(LIVE_SELLER, OTHER_SELLER)))
                .thenReturn(Map.of(LIVE_SELLER, new SellerStore("jane-shop", "Jane Shop", false)));

        var page = service.search(null, PAGE);

        assertThat(page.getTotalElements()).isEqualTo(42);
        assertThat(page.getContent()).containsExactly(
                new SellerDirectoryCardView(LIVE_SELLER, "Jane", "https://cdn/jane.png", 4.67, 3, 120L, LIVE_ID,
                        new StoreRef("jane-shop", "Jane Shop")),
                // no followers = 0 (known), no public store = null, unrated = null average
                new SellerDirectoryCardView(OTHER_SELLER, "Bob", null, null, 0, 0L, null, null));
        assertThat(meterRegistry.find(SearchSellersService.DEGRADED_FIELD_METRIC).counters()).isEmpty();
    }

    @Test
    void search_normalizesTheQueryLikeTheStoredSearchText() {
        when(directoryPort.search("jose nunez", PAGE)).thenReturn(Page.empty(PAGE));

        service.search("  JOSÉ   Núñez ", PAGE);

        verify(directoryPort).search("jose nunez", PAGE);
    }

    @Test
    void search_blankQuery_isNoFilter() {
        when(directoryPort.search("", PAGE)).thenReturn(Page.empty(PAGE));

        service.search("   ", PAGE);

        verify(directoryPort).search("", PAGE);
    }

    @Test
    void search_emptyPage_skipsTheEnrichmentLookups() {
        when(directoryPort.search(anyString(), any())).thenReturn(Page.empty(PAGE));

        assertThat(service.search("zzz", PAGE).getContent()).isEmpty();

        verifyNoInteractions(followPort, storePort);
    }

    @Test
    void search_directoryFailure_propagates() {
        when(directoryPort.search(anyString(), any())).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> service.search(null, PAGE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void search_followersFailure_degradesOnlyFollowersCount() {
        when(directoryPort.search("", PAGE)).thenReturn(twoSellers());
        when(followPort.countFollowers(any(List.class))).thenThrow(new IllegalStateException("boom"));
        when(storePort.loadPublicStores(any()))
                .thenReturn(Map.of(LIVE_SELLER, new SellerStore("jane-shop", "Jane Shop", true)));

        var cards = service.search(null, PAGE).getContent();

        assertThat(cards).extracting(SellerDirectoryCardView::followersCount).containsOnlyNulls();
        assertThat(cards.getFirst().store()).isEqualTo(new StoreRef("jane-shop", "Jane Shop"));
        assertThat(degraded("followersCount", "other")).isEqualTo(1.0);
    }

    @Test
    void search_storeFailure_degradesOnlyStore() {
        when(directoryPort.search("", PAGE)).thenReturn(twoSellers());
        when(followPort.countFollowers(any(List.class))).thenReturn(Map.of(LIVE_SELLER, 7L));
        when(storePort.loadPublicStores(any())).thenThrow(new IllegalStateException("boom"));

        var cards = service.search(null, PAGE).getContent();

        assertThat(cards).extracting(SellerDirectoryCardView::store).containsOnlyNulls();
        assertThat(cards).extracting(SellerDirectoryCardView::followersCount).containsExactly(7L, 0L);
        assertThat(degraded("store", "other")).isEqualTo(1.0);
    }

    @Test
    void search_databaseUnavailable_skipsTheRemainingLookups() {
        when(directoryPort.search("", PAGE)).thenReturn(twoSellers());
        when(followPort.countFollowers(any(List.class)))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        var cards = service.search(null, PAGE).getContent();

        assertThat(cards).extracting(SellerDirectoryCardView::followersCount).containsOnlyNulls();
        assertThat(cards).extracting(SellerDirectoryCardView::store).containsOnlyNulls();
        verifyNoInteractions(storePort);
        assertThat(degraded("followersCount", "resource")).isEqualTo(1.0);
        assertThat(degraded("store", "resource")).isEqualTo(1.0);
    }

    @Test
    void search_passesThePageRequestThrough() {
        var page = PageRequest.of(3, 50);
        when(directoryPort.search(eq(""), eq(page))).thenReturn(Page.empty(page));

        assertThat(service.search("", page).getPageable()).isEqualTo(page);
    }

    private double degraded(String field, String reason) {
        var counter = meterRegistry.find(SearchSellersService.DEGRADED_FIELD_METRIC)
                .tag("field", field).tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }
}
