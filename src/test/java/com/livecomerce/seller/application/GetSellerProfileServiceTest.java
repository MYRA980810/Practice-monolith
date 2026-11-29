package com.livecomerce.seller.application;

import com.livecomerce.seller.CountSellerEndedLivesPort;
import com.livecomerce.seller.LoadSellerCityPort;
import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadSellerIdentityPort.SellerIdentity;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.LoadSellerStorePort.SellerStore;
import com.livecomerce.seller.application.query.SellerProfileView;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLTransientConnectionException;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSellerProfileServiceTest {

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Mock LoadSellerIdentityPort    identityPort;
    @Mock LoadSellerCityPort        cityPort;
    @Mock CountSellerEndedLivesPort livesPort;
    @Mock LoadSellerRatingPort      ratingPort;
    @Mock LoadSellerStorePort       storePort;

    SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    GetSellerProfileService service;

    @BeforeEach
    void setUp() {
        service = new GetSellerProfileService(identityPort, cityPort, livesPort, ratingPort, storePort, meterRegistry);
        // lenient: the not-found tests replace it
        lenient().when(identityPort.loadSeller(SELLER_ID))
                .thenReturn(Optional.of(new SellerIdentity("jane-doe", "https://cdn/avatar.png")));
    }

    @Test
    void getProfile_assemblesEveryField() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.of("Guadalajara"));
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(12L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.of(new SellerRating(4.6, 37)));
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenReturn(Optional.of(new SellerStore("jane-shop", "Jane Shop")));

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile).isEqualTo(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", "Guadalajara", 12L, 4.6, 37L,
                new SellerProfileView.StoreRef("jane-shop", "Jane Shop")));
        assertThat(meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC).counters()).isEmpty();
    }

    @Test
    void getProfile_sellerWithoutAddressReviewsOrStore_hasEmptyButKnownFields() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.empty());
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(0L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.empty());
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile.city()).isNull();
        assertThat(profile.livesCount()).isZero();
        assertThat(profile.averageRating()).isNull();
        assertThat(profile.reviewCount()).isZero();
        assertThat(profile.store()).isNull();
    }

    @Test
    void getProfile_unknownSeller_throwsNotFoundWithoutQueryingTheOtherSources() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProfile(SELLER_ID))
                .isInstanceOf(SellerNotFoundException.class);
        verifyNoInteractions(cityPort, livesPort, ratingPort, storePort);
    }

    @Test
    void getProfile_identityLookupFailure_propagates() {
        when(identityPort.loadSeller(SELLER_ID)).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.getProfile(SELLER_ID))
                .isInstanceOf(IllegalStateException.class);
    }

    // --- ordinary failures: per-field fallback, the other lookups still run ---

    @Test
    void getProfile_cityFailure_leavesOnlyCityNull() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(3L);
        when(ratingPort.loadRating(SELLER_ID)).thenReturn(Optional.of(new SellerRating(4.0, 2)));
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenReturn(Optional.of(new SellerStore("s", "S")));

        var profile = service.getProfile(SELLER_ID);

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
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile.livesCount()).isNull();
        assertThat(profile.city()).isEqualTo("León");
    }

    @Test
    void getProfile_ratingFailure_leavesAverageAndReviewCountNull() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.empty());
        when(livesPort.countEndedLives(SELLER_ID)).thenReturn(1L);
        when(ratingPort.loadRating(SELLER_ID)).thenThrow(new IllegalStateException("boom"));
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenReturn(Optional.empty());

        var profile = service.getProfile(SELLER_ID);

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
        when(storePort.loadStoreOpenForSales(SELLER_ID)).thenThrow(new IllegalStateException("boom"));

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile.store()).isNull();
        assertThat(profile.livesCount()).isEqualTo(1L);
    }

    // --- database unavailable: skip the remaining optional lookups ---

    @Test
    void getProfile_resourceFailure_skipsTheRemainingOptionalLookups() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile).isEqualTo(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", null, null, null, null, null));
        verifyNoInteractions(livesPort, ratingPort, storePort);
        // the failed lookup and every skipped one are counted
        assertThat(degraded("city", "resource")).isEqualTo(1);
        assertThat(degraded("livesCount", "resource")).isEqualTo(1);
        assertThat(degraded("rating", "resource")).isEqualTo(1);
        assertThat(degraded("store", "resource")).isEqualTo(1);
    }

    @Test
    void getProfile_resourceFailureMidway_keepsTheFieldsAlreadyLoaded() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenReturn(Optional.of("León"));
        when(livesPort.countEndedLives(SELLER_ID))
                .thenThrow(new CannotCreateTransactionException("Could not open JPA EntityManager for transaction"));

        var profile = service.getProfile(SELLER_ID);

        assertThat(profile.city()).isEqualTo("León");
        assertThat(profile.livesCount()).isNull();
        assertThat(profile.reviewCount()).isNull();
        assertThat(profile.store()).isNull();
        verifyNoInteractions(ratingPort, storePort);
        assertThat(meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC).tag("field", "city").counter())
                .isNull();
        assertThat(degraded("livesCount", "resource")).isEqualTo(1);
        assertThat(degraded("store", "resource")).isEqualTo(1);
    }

    @Test
    void getProfile_connectionTimeoutWrappedInAnotherException_isAlsoAResourceFailure() {
        when(cityPort.loadDefaultAddressCity(SELLER_ID)).thenThrow(new IllegalStateException("wrapped",
                new SQLTransientConnectionException("HikariPool-1 - Connection is not available")));

        service.getProfile(SELLER_ID);

        verifyNoInteractions(livesPort, ratingPort, storePort);
    }

    private double degraded(String field, String reason) {
        var counter = meterRegistry.find(GetSellerProfileService.DEGRADED_FIELD_METRIC)
                .tag("field", field).tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }
}
