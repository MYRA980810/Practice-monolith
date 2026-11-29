package com.livecomerce.seller.application;

import com.livecomerce.seller.CountSellerEndedLivesPort;
import com.livecomerce.seller.LoadSellerCityPort;
import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.seller.application.query.SellerProfileView.StoreRef;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The identity lookup decides whether the profile exists (404) and its failure propagates.
 * Every other field comes from an independent source: if one fails, a WARN is logged and only
 * that field is null (never 0, so the client can tell "unknown" from "none").
 * <p>
 * Deliberately not {@code @Transactional}: a repository call failing inside a shared transaction
 * would mark it rollback-only and turn the degraded response into an error on commit.
 */
@Service
@RequiredArgsConstructor
public class GetSellerProfileService implements GetSellerProfileUseCase {

    private static final Logger log = LoggerFactory.getLogger(GetSellerProfileService.class);

    private final LoadSellerIdentityPort    identityPort;
    private final LoadSellerCityPort        cityPort;
    private final CountSellerEndedLivesPort livesPort;
    private final LoadSellerRatingPort      ratingPort;
    private final LoadSellerStorePort       storePort;

    @Override
    public SellerProfileView getProfile(UUID sellerId) {
        var identity = identityPort.loadSeller(sellerId)
                .orElseThrow(() -> new SellerNotFoundException(sellerId));

        String city = safely("city", sellerId,
                () -> cityPort.loadDefaultAddressCity(sellerId).orElse(null));
        Long livesCount = safely("livesCount", sellerId, () -> livesPort.countEndedLives(sellerId));
        // null = the source failed; empty = no reviews yet (reviewCount 0, no average).
        Optional<SellerRating> rating = safely("rating", sellerId, () -> ratingPort.loadRating(sellerId));
        StoreRef store = safely("store", sellerId, () -> storePort.loadStoreOpenForSales(sellerId)
                .map(s -> new StoreRef(s.slug(), s.name()))
                .orElse(null));

        Double averageRating = rating == null ? null : rating.map(SellerRating::averageRating).orElse(null);
        Long reviewCount     = rating == null ? null : rating.map(SellerRating::reviewCount).orElse(0L);

        return new SellerProfileView(sellerId, identity.displayName(), identity.avatarUrl(),
                city, livesCount, averageRating, reviewCount, store);
    }

    private static <T> T safely(String field, UUID sellerId, Supplier<T> loader) {
        try {
            return loader.get();
        } catch (RuntimeException e) {
            log.warn("Failed to load {} for the profile of seller {}; returning it as null", field, sellerId, e);
            return null;
        }
    }
}
