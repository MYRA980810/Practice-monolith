package com.livecomerce.seller.application;

import com.livecomerce.seller.CountSellerEndedLivesPort;
import com.livecomerce.seller.LoadSellerCityPort;
import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.seller.application.query.SellerProfileView.StoreRef;
import com.livecomerce.shared.ResourceFailures;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The identity lookup decides whether the profile exists (404) and its failure propagates.
 * Every other field comes from an independent source: if one fails, a WARN is logged and only
 * that field is null (never 0, so the client can tell "unknown" from "none").
 * <p>
 * When a lookup fails because the database is unavailable ({@link ResourceFailures}), the
 * remaining optional lookups are skipped (left null): each would otherwise wait for the
 * connection timeout and hold the request thread for several times that long.
 * <p>
 * Every field returned as null because of a failure, skipped ones included, increments
 * {@value #DEGRADED_FIELD_METRIC} tagged with {@code field} and {@code reason}
 * ({@code resource} = database unavailable, {@code other} = any other failure).
 * <p>
 * Deliberately not {@code @Transactional}: a repository call failing inside a shared transaction
 * would mark it rollback-only and turn the degraded response into an error on commit.
 */
@Service
@RequiredArgsConstructor
public class GetSellerProfileService implements GetSellerProfileUseCase {

    static final String DEGRADED_FIELD_METRIC = "seller.profile.field.degraded";

    private static final Logger log = LoggerFactory.getLogger(GetSellerProfileService.class);

    private final LoadSellerIdentityPort    identityPort;
    private final LoadSellerCityPort        cityPort;
    private final CountSellerEndedLivesPort livesPort;
    private final LoadSellerRatingPort      ratingPort;
    private final LoadSellerStorePort       storePort;
    private final SellerFollowPort          followPort;
    private final MeterRegistry             meterRegistry;

    @Override
    public SellerProfileView getProfile(UUID sellerId, UUID viewerId) {
        var identity = identityPort.loadSeller(sellerId)
                .orElseThrow(() -> new SellerNotFoundException(sellerId));

        var lookups = new OptionalLookups(sellerId);
        String city = lookups.load("city", () -> cityPort.loadDefaultAddressCity(sellerId).orElse(null));
        Long livesCount = lookups.load("livesCount", () -> livesPort.countEndedLives(sellerId));
        // null = the source failed; empty = no reviews yet (reviewCount 0, no average).
        Optional<SellerRating> rating = lookups.load("rating", () -> ratingPort.loadRating(sellerId));
        StoreRef store = lookups.load("store", () -> storePort.loadPublicStore(sellerId)
                .map(s -> new StoreRef(s.slug(), s.name(), s.openForSales()))
                .orElse(null));
        Map<Integer, Long> ratingBreakdown = lookups.load("ratingBreakdown",
                () -> allStars(ratingPort.loadStarBreakdown(sellerId)));
        Long followersCount = lookups.load("followersCount", () -> followPort.countFollowers(sellerId));
        // An anonymous viewer follows nobody: known without any lookup, so never degraded.
        Boolean isFollowing = viewerId == null ? Boolean.FALSE
                : lookups.load("isFollowing", () -> followPort.isFollowing(viewerId, sellerId));
        lookups.logSkipped();

        Double averageRating = rating == null ? null : rating.map(SellerRating::averageRating).orElse(null);
        Long reviewCount     = rating == null ? null : rating.map(SellerRating::reviewCount).orElse(0L);

        return new SellerProfileView(sellerId, identity.displayName(), identity.avatarUrl(),
                city, livesCount, averageRating, reviewCount, store, followersCount, isFollowing, ratingBreakdown);
    }

    /** Every star 1..5 in order, 0 for the ones without reviews. */
    private static Map<Integer, Long> allStars(Map<Integer, Long> counts) {
        Map<Integer, Long> breakdown = new LinkedHashMap<>();
        for (int stars = 1; stars <= 5; stars++) {
            breakdown.put(stars, counts.getOrDefault(stars, 0L));
        }
        return Collections.unmodifiableMap(breakdown);
    }

    /** Runs the optional lookups of one request, stopping at the first database outage. */
    private final class OptionalLookups {

        private final UUID sellerId;
        private final List<String> skipped = new ArrayList<>();
        private boolean databaseUnavailable;

        OptionalLookups(UUID sellerId) {
            this.sellerId = sellerId;
        }

        <T> T load(String field, Supplier<T> loader) {
            if (databaseUnavailable) {
                skipped.add(field);
                countDegraded(field, "resource");
                return null;
            }
            try {
                return loader.get();
            } catch (RuntimeException e) {
                if (ResourceFailures.isResourceFailure(e)) {
                    databaseUnavailable = true;
                    countDegraded(field, "resource");
                    log.warn("Database unavailable loading {} for the profile of seller {}; returning it and "
                            + "the remaining optional fields as null", field, sellerId, e);
                } else {
                    countDegraded(field, "other");
                    log.warn("Failed to load {} for the profile of seller {}; returning it as null", field, sellerId, e);
                }
                return null;
            }
        }

        private void countDegraded(String field, String reason) {
            meterRegistry.counter(DEGRADED_FIELD_METRIC, "field", field, "reason", reason).increment();
        }

        /** One line, no stack trace: the failure that caused the skips was already logged. */
        void logSkipped() {
            if (!skipped.isEmpty()) {
                log.warn("Skipped {} for the profile of seller {} because the database is unavailable", skipped, sellerId);
            }
        }
    }
}
