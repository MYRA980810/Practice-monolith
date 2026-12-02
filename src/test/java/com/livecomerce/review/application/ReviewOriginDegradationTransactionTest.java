package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.review.application.port.out.LoadBuyerNamesPort;
import com.livecomerce.review.application.port.out.LoadStoreOwnerPort;
import com.livecomerce.review.application.port.out.ReviewPersistencePort;
import com.livecomerce.review.domain.Review;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * The review lists run in a read-only transaction. A failing origin lookup that is itself
 * transactional (as every Spring Data repository call is) would mark that shared transaction
 * rollback-only, and the degraded page would then fail on commit with UnexpectedRollbackException.
 * Real transaction manager (Flyway-migrated PostgreSQL); the test method runs outside any test
 * transaction so the service's own transaction is the outermost one and actually commits.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListSellerReviewsService.class, PurchaseOriginResolver.class,
        ReviewOriginDegradationTransactionTest.Config.class})
class ReviewOriginDegradationTransactionTest {

    @TestConfiguration
    static class Config {
        @Bean MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean LoadOrderSaleOriginsPort failingSaleOriginsPort() {
            return new FailingSaleOriginsPort();
        }
    }

    /** Fails inside its own (participating) transaction, like a repository whose database is down. */
    static class FailingSaleOriginsPort implements LoadOrderSaleOriginsPort {
        @Override
        @Transactional(readOnly = true)
        public Map<UUID, SaleOrigin> loadSaleOrigins(Collection<UUID> orderIds) {
            throw new DataAccessResourceFailureException("orders unavailable");
        }
    }

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Autowired ListSellerReviewsService service;

    @MockitoBean ReviewPersistencePort reviewPersistencePort;
    @MockitoBean LoadBuyerNamesPort loadBuyerNamesPort;
    @MockitoBean LoadStoreOwnerPort loadStoreOwnerPort;
    @MockitoBean LoadLiveTitlesPort liveTitlesPort;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void listBySeller_whenTheOriginLookupFailsTransactionally_stillCommitsAndReturnsThePage() {
        var review = Review.create(UUID.randomUUID(), SELLER_ID, null, UUID.randomUUID(), 5, 5, 5, 5, null, true);
        when(reviewPersistencePort.findBySellerId(eq(SELLER_ID), any())).thenReturn(new PageImpl<>(List.of(review)));

        var page = service.listBySeller(SELLER_ID, PageRequest.of(0, 20));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().getFirst().salesChannel()).isNull();
        assertThat(page.getContent().getFirst().purchasedInLiveTitle()).isNull();
    }
}
