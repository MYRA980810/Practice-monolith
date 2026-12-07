package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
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
 * Every sync re-reads its source through the owner's port <em>inside</em> the seller's advisory
 * lock, in the caller's transaction (or a new one): lock, read, write, commit. A concurrent sync
 * for the same seller and owner waits for the commit and then reads at least that data, so the
 * last write always carries the newest snapshot.
 */
@Service
@RequiredArgsConstructor
public class SellerDirectoryService implements SellerDirectoryApi {

    private final SellerDirectoryPort port;
    private final LoadSellerActiveLivePort activeLivePort;
    private final LoadSellerRatingPort ratingPort;
    private final LoadSellerDirectoryIdentityPort identityPort;

    @Override
    @Transactional
    public boolean syncIdentity(UUID sellerId) {
        port.lockForSync(sellerId, SyncScope.IDENTITY);
        return identityPort.loadIdentity(sellerId)
                .map(i -> port.upsertIdentity(new Identity(sellerId, i.displayName(), i.avatarUrl(),
                        SellerSearchText.of(i.alias(), i.firstName(), i.lastName()), i.eligible(), i.createdAt())))
                .orElseGet(() -> port.markIneligible(sellerId));
    }

    @Override
    @Transactional
    public boolean syncLive(UUID sellerId) {
        port.lockForSync(sellerId, SyncScope.LIVE);
        return port.upsertLive(sellerId, activeLivePort.loadActiveLiveId(sellerId).orElse(null));
    }

    @Override
    @Transactional
    public boolean syncRating(UUID sellerId) {
        port.lockForSync(sellerId, SyncScope.RATING);
        var rating = ratingPort.loadRating(sellerId);
        return port.upsertRating(sellerId,
                rating.map(r -> BigDecimal.valueOf(r.averageRating())).orElse(null),
                rating.map(SellerRating::reviewCount).orElse(0L));
    }
}
