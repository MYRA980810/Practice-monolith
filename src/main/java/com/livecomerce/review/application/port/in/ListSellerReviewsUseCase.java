package com.livecomerce.review.application.port.in;

import com.livecomerce.review.application.query.ReviewView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Reviews belong to the seller; a store shows its owner's reviews. Unknown sellers and
 * stores yield an empty page, indistinguishable from one without reviews.
 */
public interface ListSellerReviewsUseCase {

    Page<ReviewView> listBySeller(UUID sellerId, Pageable pageable);

    Page<ReviewView> listByStore(UUID storeId, Pageable pageable);
}
