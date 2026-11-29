package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.seller.application.ResourceFailures;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Pins what a Hikari connection timeout actually surfaces as through Spring Data JPA here
 * (DataAccessResourceFailureException wrapping Hibernate's JDBCConnectionException), so the seller
 * profile's short-circuit keeps recognising a database outage. The pool is exhausted by holding
 * every connection; it is not suspended, because a suspended Hikari pool blocks without timing out.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SellerProfileLivesCountAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {
        // Flyway needs more than one connection at startup.
        "spring.datasource.hikari.maximum-pool-size=3",
        "spring.datasource.hikari.connection-timeout=250"
})
class PoolExhaustionIsResourceFailureTest {

    @Autowired SellerProfileLivesCountAdapter adapter;
    @Autowired DataSource dataSource;

    @Test
    void connectionTimeout_isClassifiedAsAResourceFailure() throws Exception {
        Throwable failure;
        try (var c1 = dataSource.getConnection(); var c2 = dataSource.getConnection(); var c3 = dataSource.getConnection()) {
            failure = catchThrowable(() -> adapter.countEndedLives(UUID.randomUUID()));
        }

        assertThat(failure).isNotNull();
        assertThat(ResourceFailures.isResourceFailure(failure)).isTrue();
    }
}
