package com.livecomerce.live.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL (Flyway-migrated, rolled back per test). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(LiveTitlesAdapter.class)
class LiveTitlesAdapterTest {

    @Autowired LiveTitlesAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void loadTitles_returnsTheTitleOfEachRequestedLive_whateverItsStatus() {
        var seller = seedSeller();
        var ended     = seedLive(seller, "Spring drop", "ENDED");
        var cancelled = seedLive(seller, "Cancelled one", "CANCELLED");
        seedLive(seller, "Not requested", "ENDED");

        assertThat(adapter.loadTitles(Set.of(ended, cancelled, UUID.randomUUID())))
                .isEqualTo(Map.of(ended, "Spring drop", cancelled, "Cancelled one"));
    }

    @Test
    void loadTitles_noIds_isEmpty() {
        assertThat(adapter.loadTitles(Set.of())).isEmpty();
    }

    private UUID seedSeller() {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'Seller')
                """, userId, "seller-" + userId + "@test.com");
        return userId;
    }

    private UUID seedLive(UUID sellerId, String title, String status) {
        var liveId = UUID.randomUUID();
        jdbc.update("INSERT INTO lives (id, seller_id, title, status, peak_viewers) VALUES (?, ?, ?, ?, 0)",
                liveId, sellerId, title, status);
        return liveId;
    }
}
