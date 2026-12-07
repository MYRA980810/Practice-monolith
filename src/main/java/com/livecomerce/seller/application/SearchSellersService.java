package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.seller.LoadSellerStorePort.SellerStore;
import com.livecomerce.seller.application.port.in.SearchSellersUseCase;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.query.SellerDirectoryCardView;
import com.livecomerce.seller.application.query.SellerDirectoryCardView.StoreRef;
import com.livecomerce.seller.application.query.SellerDirectoryEntry;
import com.livecomerce.seller.domain.SellerSearchText;
import com.livecomerce.shared.ResourceFailures;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * One directory query decides the page and its failure propagates. Followers and stores are then
 * loaded in one batch each for the whole page; if one fails, a WARN is logged and only that field
 * is null on every card (never 0, so the client can tell "unknown" from "none").
 * <p>
 * Same degradation rules as {@link GetSellerProfileService}: a database outage
 * ({@link ResourceFailures}) skips the remaining lookups, and every degraded field increments
 * {@value #DEGRADED_FIELD_METRIC} tagged with {@code field} and {@code reason}
 * ({@code resource} or {@code other}).
 * <p>
 * Deliberately not {@code @Transactional}: a failing enrichment inside a shared transaction would
 * mark it rollback-only and turn the degraded response into an error on commit.
 */
@Service
@RequiredArgsConstructor
public class SearchSellersService implements SearchSellersUseCase {

    static final String DEGRADED_FIELD_METRIC = "seller.directory.field.degraded";

    private static final Logger log = LoggerFactory.getLogger(SearchSellersService.class);

    private final SellerDirectoryPort directoryPort;
    private final SellerFollowPort    followPort;
    private final LoadSellerStorePort storePort;
    private final MeterRegistry       meterRegistry;

    @Override
    public Page<SellerDirectoryCardView> search(String query, Pageable pageable) {
        var page = directoryPort.search(SellerSearchText.normalizeQuery(query), pageable);
        if (page.isEmpty()) {
            return page.map(entry -> card(entry, Map.of(), Map.of()));
        }
        List<UUID> sellerIds = page.getContent().stream().map(SellerDirectoryEntry::sellerId).toList();

        var lookups = new PageLookups();
        Map<UUID, Long> followers = lookups.load("followersCount", () -> followPort.countFollowers(sellerIds));
        Map<UUID, SellerStore> stores = lookups.load("store", () -> storePort.loadPublicStores(sellerIds));
        lookups.logSkipped();

        return page.map(entry -> card(entry, followers, stores));
    }

    /** A null map means its lookup failed: the field is then null on the card. */
    private static SellerDirectoryCardView card(SellerDirectoryEntry entry, Map<UUID, Long> followers,
                                                Map<UUID, SellerStore> stores) {
        Long followersCount = followers == null ? null : followers.getOrDefault(entry.sellerId(), 0L);
        var store = stores == null ? null : stores.get(entry.sellerId());
        return new SellerDirectoryCardView(entry.sellerId(), entry.displayName(), entry.avatarUrl(),
                rounded(entry.averageRating()), entry.reviewCount(), followersCount, entry.liveId(),
                store == null ? null : new StoreRef(store.slug(), store.name()));
    }

    private static Double rounded(BigDecimal average) {
        return average == null ? null : average.setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /** Runs the optional lookups of one page, stopping at the first database outage. */
    private final class PageLookups {

        private final List<String> skipped = new ArrayList<>();
        private boolean databaseUnavailable;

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
                    log.warn("Database unavailable loading {} for the seller directory; returning it and the "
                            + "remaining optional fields as null", field, e);
                } else {
                    countDegraded(field, "other");
                    log.warn("Failed to load {} for the seller directory; returning it as null", field, e);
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
                log.warn("Skipped {} for the seller directory because the database is unavailable", skipped);
            }
        }
    }
}
