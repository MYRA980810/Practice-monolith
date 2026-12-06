package com.livecomerce.seller.application;

import com.livecomerce.seller.SellerDirectoryApi;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.Identity;
import com.livecomerce.seller.domain.SellerSearchText;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Not {@code @Transactional}: each sync is a single upsert statement, and the callers push
 * snapshots from their own event listeners.
 */
@Service
@RequiredArgsConstructor
public class SellerDirectoryService implements SellerDirectoryApi {

    private final SellerDirectoryPort port;

    @Override
    public void syncIdentity(IdentitySnapshot s) {
        port.upsertIdentity(new Identity(s.sellerId(), s.displayName(), s.avatarUrl(),
                SellerSearchText.of(s.alias(), s.firstName(), s.lastName()), s.eligible(), s.createdAt()));
    }

    @Override
    public void syncLive(UUID sellerId, UUID activeLiveId) {
        port.upsertLive(sellerId, activeLiveId);
    }

    @Override
    public void syncRating(UUID sellerId, BigDecimal averageOrNull, long count) {
        port.upsertRating(sellerId, count > 0 ? averageOrNull : null, count);
    }
}
