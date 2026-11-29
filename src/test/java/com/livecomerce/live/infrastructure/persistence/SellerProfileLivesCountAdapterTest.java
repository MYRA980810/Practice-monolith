package com.livecomerce.live.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL (Flyway-migrated, rolled back per test): the status column is stored as its code. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SellerProfileLivesCountAdapter.class)
class SellerProfileLivesCountAdapterTest {

    @Autowired SellerProfileLivesCountAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void countEndedLives_countsOnlyTheSellersEndedLives() {
        var seller = seedSeller();
        var other  = seedSeller();
        seedLive(seller, "ENDED");
        seedLive(seller, "ENDED");
        seedLive(seller, "LIVE");
        seedLive(seller, "SCHEDULED");
        seedLive(seller, "CANCELLED");
        seedLive(other, "ENDED");

        assertThat(adapter.countEndedLives(seller)).isEqualTo(2);
    }

    @Test
    void countEndedLives_sellerWithoutLives_isZero() {
        assertThat(adapter.countEndedLives(seedSeller())).isZero();
    }

    private UUID seedSeller() {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'Seller')
                """, userId, "seller-" + userId + "@test.com");
        return userId;
    }

    private void seedLive(UUID sellerId, String status) {
        jdbc.update("""
                INSERT INTO lives (id, seller_id, title, status, peak_viewers)
                VALUES (?, ?, 'Live', ?, 0)
                """, UUID.randomUUID(), sellerId, status);
    }
}
