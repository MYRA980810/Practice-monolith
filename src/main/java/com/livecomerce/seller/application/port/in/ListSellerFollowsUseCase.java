package com.livecomerce.seller.application.port.in;

import com.livecomerce.seller.application.query.FollowedSellerView;
import com.livecomerce.seller.application.query.FollowerView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Paginated follow lists, newest follow first. */
public interface ListSellerFollowsUseCase {

    /** @throws com.livecomerce.seller.application.SellerNotFoundException unknown or inactive seller */
    Page<FollowerView> listFollowers(UUID sellerId, Pageable pageable);

    Page<FollowedSellerView> listFollowedSellers(UUID followerId, Pageable pageable);
}
