package com.livecomerce.review.application;

import com.livecomerce.review.application.PurchaseOriginResolver.PurchaseOrigin;
import com.livecomerce.review.application.port.in.ListSellerReviewsUseCase;
import com.livecomerce.review.application.port.out.LoadBuyerNamesPort;
import com.livecomerce.review.application.port.out.LoadStoreOwnerPort;
import com.livecomerce.review.application.port.out.ReviewPersistencePort;
import com.livecomerce.review.application.query.ReviewView;
import com.livecomerce.review.domain.Review;
import com.livecomerce.review.domain.ReviewPhoto;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListSellerReviewsService implements ListSellerReviewsUseCase {

    private static final String ANONYMOUS_LABEL = "Comprador verificado";

    private final ReviewPersistencePort reviewPersistencePort;
    private final LoadBuyerNamesPort loadBuyerNamesPort;
    private final LoadStoreOwnerPort loadStoreOwnerPort;
    private final PurchaseOriginResolver purchaseOriginResolver;

    @Override
    public Page<ReviewView> listBySeller(UUID sellerId, Pageable pageable) {
        var page = reviewPersistencePort.findBySellerId(sellerId, pageable);

        Set<UUID> buyerIds = page.getContent().stream()
                .filter(r -> !r.isAnonymous())
                .map(Review::getBuyerId)
                .collect(Collectors.toSet());
        var names = buyerIds.isEmpty() ? Map.<UUID, String>of() : loadBuyerNamesPort.loadNames(buyerIds);

        var origins = purchaseOriginResolver.resolve(page.getContent());

        return page.map(review -> toView(review, names, origins));
    }

    @Override
    public Page<ReviewView> listByStore(UUID storeId, Pageable pageable) {
        return loadStoreOwnerPort.loadOwnerId(storeId)
                .map(ownerId -> listBySeller(ownerId, pageable))
                .orElseGet(() -> Page.empty(pageable));
    }

    private ReviewView toView(Review review, Map<UUID, String> names, Map<UUID, PurchaseOrigin> origins) {
        var origin = origins.get(review.getOrderId());
        var displayName = review.isAnonymous() ? ANONYMOUS_LABEL : names.get(review.getBuyerId());
        var photoUrls = review.getPhotos().stream()
                .sorted(Comparator.comparingInt(ReviewPhoto::getPosition))
                .map(ReviewPhoto::getUrl)
                .toList();
        var productRatings = review.getProductRatings().stream()
                .map(pr -> new ReviewView.ProductRatingInfo(pr.getProductId(), pr.getRating()))
                .toList();
        return new ReviewView(
                review.getOrderId(),
                review.getSellerId(),
                review.getStoreId(),
                displayName,
                review.getDescriptionAccuracyRating(),
                review.getPackagingConditionRating(),
                review.getDeliveryTimelinessRating(),
                review.getSellerAttentionRating(),
                review.getRankingImpactScore(),
                review.getComment(),
                review.isAnonymous(),
                photoUrls,
                productRatings,
                review.getCreatedAt(),
                review.overallRating(),
                origin == null ? null : origin.salesChannel(),
                origin == null ? null : origin.liveTitle()
        );
    }
}
