package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadUserCardsPort;
import com.livecomerce.seller.LoadUserCardsPort.UserCard;
import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.seller.application.port.in.ListSellerFollowsUseCase;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.port.out.SellerFollowPort.FollowRow;
import com.livecomerce.seller.application.query.FollowedSellerView;
import com.livecomerce.seller.application.query.FollowerView;
import com.livecomerce.seller.domain.CannotFollowSelfException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Follows are keyed by the seller account. A seller "exists" for following purposes only while it
 * is an active SELLER (same rule as the public profile, via {@link LoadSellerIdentityPort}).
 * <p>
 * Not {@code @Transactional}: each port call is a single statement, and live start calls
 * {@link #loadFollowerIds} inside its own transaction.
 */
@Service
@RequiredArgsConstructor
public class SellerFollowService implements SellerFollowApi, ListSellerFollowsUseCase {

    private final SellerFollowPort       followPort;
    private final LoadSellerIdentityPort identityPort;
    private final LoadUserCardsPort      userCardsPort;

    @Override
    public void follow(UUID followerId, UUID sellerId) {
        if (followerId.equals(sellerId)) {
            throw new CannotFollowSelfException();
        }
        requireActiveSeller(sellerId);
        followPort.followIfAbsent(followerId, sellerId);
    }

    @Override
    public boolean tryFollow(UUID followerId, UUID sellerId) {
        if (followerId.equals(sellerId) || identityPort.loadSeller(sellerId).isEmpty()) {
            return false;
        }
        followPort.followIfAbsent(followerId, sellerId);
        return true;
    }

    @Override
    public void unfollow(UUID followerId, UUID sellerId) {
        followPort.unfollow(followerId, sellerId);
    }

    @Override
    public boolean isFollowing(UUID followerId, UUID sellerId) {
        return followPort.isFollowing(followerId, sellerId);
    }

    @Override
    public long countFollowers(UUID sellerId) {
        return followPort.countFollowers(sellerId);
    }

    @Override
    public Map<UUID, Long> countFollowers(Collection<UUID> sellerIds) {
        if (sellerIds.isEmpty()) {
            return Map.of();
        }
        return followPort.countFollowers(sellerIds);
    }

    @Override
    public List<UUID> loadFollowerIds(UUID sellerId) {
        return followPort.loadFollowerIds(sellerId);
    }

    @Override
    public Page<FollowerView> listFollowers(UUID sellerId, Pageable pageable) {
        requireActiveSeller(sellerId);
        var rows = followPort.findFollowers(sellerId, pageable);
        var cards = cardsOf(rows);
        return rows.map(row -> {
            var card = cards.get(row.userId());
            return new FollowerView(row.userId(), card == null ? null : card.displayName(),
                    card == null ? null : card.avatarUrl(), row.followedAt());
        });
    }

    @Override
    public Page<FollowedSellerView> listFollowedSellers(UUID followerId, Pageable pageable) {
        var rows = followPort.findFollowed(followerId, pageable);
        var cards = cardsOf(rows);
        return rows.map(row -> {
            var card = cards.get(row.userId());
            return new FollowedSellerView(row.userId(), card == null ? null : card.displayName(),
                    card == null ? null : card.avatarUrl(), row.followedAt());
        });
    }

    private void requireActiveSeller(UUID sellerId) {
        if (identityPort.loadSeller(sellerId).isEmpty()) {
            throw new SellerNotFoundException(sellerId);
        }
    }

    /** One batched lookup per page (no N+1). */
    private Map<UUID, UserCard> cardsOf(Page<FollowRow> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        return userCardsPort.loadCards(rows.getContent().stream().map(FollowRow::userId).toList());
    }
}
