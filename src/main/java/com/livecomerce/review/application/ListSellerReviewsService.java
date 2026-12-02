package com.livecomerce.review.application;

import com.livecomerce.review.application.port.in.ListSellerReviewsUseCase;
import com.livecomerce.review.application.port.out.LoadBuyerNamesPort;
import com.livecomerce.review.application.port.out.LoadStoreOwnerPort;
import com.livecomerce.review.application.port.out.ReviewPersistencePort;
import com.livecomerce.review.application.query.ReviewView;
import com.livecomerce.review.domain.Review;
import com.livecomerce.review.domain.ReviewPhoto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The page (and the lazy photos and product ratings it maps) is loaded in one short read-only
 * transaction that is committed before the purchase origins are resolved, with no transaction
 * active: a failing origin lookup can then neither roll back the page nor hold a second connection
 * while the first is still open (see {@link PurchaseOriginResolver}).
 */
@Service
public class ListSellerReviewsService implements ListSellerReviewsUseCase {

    private static final String ANONYMOUS_LABEL = "Comprador verificado";

    private final ReviewPersistencePort reviewPersistencePort;
    private final LoadBuyerNamesPort loadBuyerNamesPort;
    private final LoadStoreOwnerPort loadStoreOwnerPort;
    private final PurchaseOriginResolver purchaseOriginResolver;
    private final TransactionOperations readOnlyTransaction;

    @Autowired
    public ListSellerReviewsService(ReviewPersistencePort reviewPersistencePort, LoadBuyerNamesPort loadBuyerNamesPort,
                                    LoadStoreOwnerPort loadStoreOwnerPort, PurchaseOriginResolver purchaseOriginResolver,
                                    PlatformTransactionManager transactionManager) {
        this(reviewPersistencePort, loadBuyerNamesPort, loadStoreOwnerPort, purchaseOriginResolver,
                ReviewTransactions.readOnly(transactionManager));
    }

    ListSellerReviewsService(ReviewPersistencePort reviewPersistencePort, LoadBuyerNamesPort loadBuyerNamesPort,
                             LoadStoreOwnerPort loadStoreOwnerPort, PurchaseOriginResolver purchaseOriginResolver,
                             TransactionOperations readOnlyTransaction) {
        this.reviewPersistencePort = reviewPersistencePort;
        this.loadBuyerNamesPort = loadBuyerNamesPort;
        this.loadStoreOwnerPort = loadStoreOwnerPort;
        this.purchaseOriginResolver = purchaseOriginResolver;
        this.readOnlyTransaction = readOnlyTransaction;
    }

    @Override
    public Page<ReviewView> listBySeller(UUID sellerId, Pageable pageable) {
        var page = readOnlyTransaction.execute(status -> loadPage(sellerId, pageable));
        return ReviewTransactions.withOrigins(page, purchaseOriginResolver);
    }

    @Override
    public Page<ReviewView> listByStore(UUID storeId, Pageable pageable) {
        var page = readOnlyTransaction.execute(status -> loadStoreOwnerPort.loadOwnerId(storeId)
                .map(ownerId -> loadPage(ownerId, pageable))
                .orElseGet(() -> Page.empty(pageable)));
        return ReviewTransactions.withOrigins(page, purchaseOriginResolver);
    }

    /** Must run inside the page transaction: maps the lazy collections into plain views. */
    private Page<ReviewView> loadPage(UUID sellerId, Pageable pageable) {
        var page = reviewPersistencePort.findBySellerId(sellerId, pageable);

        Set<UUID> buyerIds = page.getContent().stream()
                .filter(r -> !r.isAnonymous())
                .map(Review::getBuyerId)
                .collect(Collectors.toSet());
        var names = buyerIds.isEmpty() ? Map.<UUID, String>of() : loadBuyerNamesPort.loadNames(buyerIds);

        return page.map(review -> toView(review, names));
    }

    private ReviewView toView(Review review, Map<UUID, String> names) {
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
                null,
                null
        );
    }
}
