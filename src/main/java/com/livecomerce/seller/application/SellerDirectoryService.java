package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.SellerDirectoryApi;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.Identity;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.SyncScope;
import com.livecomerce.seller.domain.SellerSearchText;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Live and rating syncs re-read their source through the owner's port <em>inside</em> the seller's
 * advisory lock, in the caller's transaction (or a new one): lock, read, write, commit. A
 * concurrent sync for the same seller waits for the commit and then reads at least that data, so
 * the last write always carries the newest snapshot. The identity sync is a single upsert.
 */
@Service
@RequiredArgsConstructor
public class SellerDirectoryService implements SellerDirectoryApi {

    private final SellerDirectoryPort port;
    private final LoadSellerActiveLivePort activeLivePort;
    private final LoadSellerRatingPort ratingPort;

    @Override
    public void syncIdentity(IdentitySnapshot s) {
        port.upsertIdentity(new Identity(s.sellerId(), s.displayName(), s.avatarUrl(),
                SellerSearchText.of(s.alias(), s.firstName(), s.lastName()), s.eligible(), s.createdAt()));
    }

    @Override
    @Transactional
    public void syncLive(UUID sellerId) {
        port.lockForSync(sellerId, SyncScope.LIVE);
        port.upsertLive(sellerId, activeLivePort.loadActiveLiveId(sellerId).orElse(null));
    }

    @Override
    @Transactional
    public void syncRating(UUID sellerId) {
        port.lockForSync(sellerId, SyncScope.RATING);
        var rating = ratingPort.loadRating(sellerId);
        port.upsertRating(sellerId,
                rating.map(r -> BigDecimal.valueOf(r.averageRating())).orElse(null),
                rating.map(SellerRating::reviewCount).orElse(0L));
    }
}
