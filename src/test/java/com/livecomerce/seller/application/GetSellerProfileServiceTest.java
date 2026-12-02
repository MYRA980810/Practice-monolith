package com.livecomerce.seller.application;

import com.livecomerce.seller.CountSellerEndedLivesPort;
import com.livecomerce.seller.LoadSellerCityPort;
import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadSellerIdentityPort.SellerIdentity;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.LoadSellerStorePort.SellerStore;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.seller.application.query.SellerProfileView.StoreRef;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLTransientConnectionException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSellerProfileServiceTest {

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID VIEWER_ID = UUID.randomUUID();

    @Mock LoadSellerIdentityPort    identityPort;
    @Mock LoadSellerCityPort        cityPort;
    @Mock CountSellerEndedLivesPort livesPort;
    @Mock LoadSellerRatingPort      ratingPort;
    @Mock LoadSellerStorePort       storePort;
    @Mock SellerFollowPort          followPort;

    SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    GetSellerProfileService service;

    @BeforeEach
    void setUp() {
        service = new GetSellerProfileService(identityPort, cityPort, livesPort, ratingPort, storePort, followPort,
                meterRegistry);
        // lenient: the not-found tests replace it
        lenient().when(identityPort.loadSeller(SELLER_ID))
                .thenReturn(Optional.of(new SellerIdentity("jane-doe", "https://cdn/avatar.png")));
    }

    @Test
    void getProfile_assemblesEveryField() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.of("Guadalajara"));
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(12L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.of(new SellerRating(4.6, 37)));
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.of(new SellerStore("jane-shop", "Jane Shop", true)));
        when(ratingPort.loadStarBreakdown(SELLER_ID)).thenReturn(Map.of(3, 1L, 4, 9L, 5, 27L));
        when(followPort.countFollowers(SELLER_ID)).thenReturn(120L);
        when(followPort.isFollowing(VIEWER_ID, SELLER_ID)).thenReturn(true);

        var profile = service.getProfile(SELLER_ID, VIEWER_ID);

        assertThat(profile).isEqualTo(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", "Guadalajara", 12L, 4.6, 37L,
                new StoreRef("jane-shop", "Jane Shop", true), 120L, true,
                Map.of(1, 0L, 2, 0L, 3, 1L, 4, 9L, 5, 27L)));
        assertThat(profile.ratingBreakdown().keySet()).containsExactly(1, 2, 3, 4, 5);
        assertThat(meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC).counters()).isEmpty();
    }

    @Test
    void getProfile_temporarilyClosedStore_isShownAsNotOpenForSales() {
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.of(new SellerStore("jane-shop", "Jane Shop", false)));

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.store()).isEqualTo(new StoreRef("jane-shop", "Jane Shop", false));
    }

    @Test
    void getProfile_withoutReviews_hasAZeroForEveryStar() {
        when(ratingPort.loadStarBreakdown(SELLER_ID)).thenReturn(Map.of());

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.ratingBreakdown()).isEqualTo(Map.of(1, 0L, 2, 0L, 3, 0L, 4, 0L, 5, 0L));
    }

    @Test
    void getProfile_anonymousViewer_isNotFollowingAndNeverQueriesTheFollow() {
        when(followPort.countFollowers(SELLER_ID)).thenReturn(3L);

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.followersCount()).isEqualTo(3L);
        assertThat(profile.isFollowing()).isFalse();
        verify(followPort, never()).isFollowing(any(), any());
    }

    @Test
    void getProfile_viewerNotFollowing_isFalse() {
        when(followPort.isFollowing(VIEWER_ID, SELLER_ID)).thenReturn(false);

        assertThat(service.getProfile(SELLER_ID, VIEWER_ID).isFollowing()).isFalse();
    }

    @Test
    void getProfile_breakdownAndFollowFailures_leaveOnlyThoseFieldsNull() {
        when(ratingPort.loadStarBreakdown(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(followPort.countFollowers(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(followPort.isFollowing(VIEWER_ID, SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(4L);

        var profile = service.getProfile(SELLER_ID, VIEWER_ID);

        assertThat(profile.ratingBreakdown()).isNull();
        assertThat(profile.followersCount()).isNull();
        assertThat(profile.isFollowing()).isNull();
        assertThat(profile.livesCount()).isEqualTo(4L);
        assertThat(degraded("ratingBreakdown", "other")).isEqualTo(1);
        assertThat(degraded("followersCount", "other")).isEqualTo(1);
        assertThat(degraded("isFollowing", "other")).isEqualTo(1);
    }

    @Test
    void getProfile_sellerWithoutAddressReviewsOrStore_hasEmptyButKnownFields() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.empty());
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(0L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.empty());
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.city()).isNull();
        assertThat(profile.livesCount()).isZero();
        assertThat(profile.averageRating()).isNull();
        assertThat(profile.reviewCount()).isZero();
        assertThat(profile.store()).isNull();
    }

    @Test
    void getProfile_unknownSeller_throwsNotFoundWithoutQueryingTheOtherSources() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProfile(SELLER_ID, null))
                .isInstanceOf(SellerNotFoundException.class);
        verifyNoInteractions(cityPort, livesPort, ratingPort, storePort, followPort);
    }

    @Test
    void getProfile_identityLookupFailure_propagates() {
        when(identityPort.loadSeller(SELLER_ID)).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.getProfile(SELLER_ID, null))
                .isInstanceOf(IllegalStateException.class);
    }

    // --- ordinary failures: per-field fallback, the other lookups still run ---

    @Test
    void getProfile_cityFailure_leavesOnlyCityNull() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(3L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.of(new SellerRating(4.0, 2)));
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.of(new SellerStore("s", "S", true)));

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.city()).isNull();
        assertThat(profile.displayName()).isEqualTo("jane-doe");
        assertThat(profile.livesCount()).isEqualTo(3L);
        assertThat(profile.averageRating()).isEqualTo(4.0);
        assertThat(profile.store()).isNotNull();
        assertThat(degraded("city", "other")).isEqualTo(1);
        assertThat(meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC).counters()).hasSize(1);
    }

    @Test
    void getProfile_livesCountFailure_leavesLivesCountNullNotZero() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.of("León"));
        when(livesPort.countEndedLives(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.empty());
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.livesCount()).isNull();
        assertThat(profile.city()).isEqualTo("León");
    }

    @Test
    void getProfile_ratingFailure_leavesAverageAndReviewCountNull() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.empty());
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(1L);
        when(ratingPort.loadRating(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(storePort.loadPublicStore(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.averageRating()).isNull();
        assertThat(profile.reviewCount()).isNull();
        assertThat(profile.livesCount()).isEqualTo(1L);
        assertThat(degraded("rating", "other")).isEqualTo(1);
    }

    @Test
    void getProfile_storeFailure_leavesStoreNull() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.empty());
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(1L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.empty());
        when(storePort.loadPublicStore(SELLER_ID)).thenThrow(new IllegalStateException("boom"));

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.store()).isNull();
        assertThat(profile.livesCount()).isEqualTo(1L);
    }

    // --- database unavailable: skip the remaining optional lookups ---

    @Test
    void getProfile_resourceFailure_skipsTheRemainingOptionalLookups() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile).isEqualTo(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", null, null, null, null, null, null, false, null));
        verifyNoInteractions(livesPort, ratingPort, storePort, followPort);
        // the failed lookup and every skipped one are counted
        assertThat(degraded("city", "resource")).isEqualTo(1);
        assertThat(degraded("livesCount", "resource")).isEqualTo(1);
        assertThat(degraded("rating", "resource")).isEqualTo(1);
        assertThat(degraded("store", "resource")).isEqualTo(1);
        assertThat(degraded("ratingBreakdown", "resource")).isEqualTo(1);
        assertThat(degraded("followersCount", "resource")).isEqualTo(1);
    }

    @Test
    void getProfile_resourceFailure_withAViewer_leavesIsFollowingUnknown() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        var profile = service.getProfile(SELLER_ID, VIEWER_ID);

        assertThat(profile.isFollowing()).isNull();
        verifyNoInteractions(followPort);
        assertThat(degraded("isFollowing", "resource")).isEqualTo(1);
    }

    @Test
    void getProfile_resourceFailureMidway_keepsTheFieldsAlreadyLoaded() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.of("León"));
        when(livesPort.countEndedLives(SELLER_ID))
                .thenThrow(new CannotCreateTransactionException("Could not open JPA EntityManager for transaction"));

        var profile = service.getProfile(SELLER_ID, null);

        assertThat(profile.city()).isEqualTo("León");
        assertThat(profile.livesCount()).isNull();
        assertThat(profile.reviewCount()).isNull();
        assertThat(profile.store()).isNull();
        verifyNoInteractions(ratingPort, storePort, followPort);
        assertThat(meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC).tag("field", "city").counter())
                .isNull();
        assertThat(degraded("livesCount", "resource")).isEqualTo(1);
        assertThat(degraded("store", "resource")).isEqualTo(1);
    }

    @Test
    void getProfile_connectionTimeoutWrappedInAnotherException_isAlsoAResourceFailure() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenThrow(new IllegalStateException("wrapped",
                new SQLTransientConnectionException("HikariPool-1 - Connection is not available")));

        service.getProfile(SELLER_ID, null);

        verifyNoInteractions(livesPort, ratingPort, storePort, followPort);
    }

    private double degraded(String field, String reason) {
        var counter = meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC)
                .tag("field", field).tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }
}
