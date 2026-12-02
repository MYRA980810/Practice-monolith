package com.livecomerce.review.application;

import com.livecomerce.review.application.query.ReviewView;
import org.springframework.data.domain.Page;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/** The two steps every review list shares: a read-only page transaction, then origins outside it. */
final class ReviewTransactions {

    private ReviewTransactions() {}

    static TransactionOperations readOnly(PlatformTransactionManager transactionManager) {
        var template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template;
    }

    /**
     * Fills salesChannel and purchasedInLiveTitle of an already loaded page. Call it after the page
     * transaction committed: the views are plain records, so nothing lazy is touched here.
     */
    static Page<ReviewView> withOrigins(Page<ReviewView> page, PurchaseOriginResolver resolver) {
        var origins = resolver.resolve(page.getContent().stream().map(ReviewView::orderId).toList());
        return page.map(view -> {
            var origin = origins.get(view.orderId());
            return origin == null ? view : view.withOrigin(origin.salesChannel(), origin.liveTitle());
        });
    }
}
