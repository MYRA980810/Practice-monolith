package com.livecomerce.live.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real PostgreSQL (Flyway-migrated, rolled back per test). The rule must match the V70 backfill:
 * LIVE or RECONNECTING, most recent started_at (nulls last), ties by id descending.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SellerActiveLiveAdapter.class)
class SellerActiveLiveAdapterTest {

    private static final Instant BASE = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired SellerActiveLiveAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void loadActiveLiveId_picksTheMostRecentlyStartedLiveOrReconnectingLive() {
        var seller = seedSeller();
        seedLive(seller, "LIVE", BASE);
        var reconnecting = seedLive(seller, "RECONNECTING", BASE.plusSeconds(60));
        seedLive(seller, "ENDED", BASE.plusSeconds(120));
        seedLive(seller, "SCHEDULED", null);
        seedLive(seller, "CANCELLED", BASE.plusSeconds(180));
        seedLive(seedSeller(), "LIVE", BASE.plusSeconds(240));

        assertThat(adapter.loadActiveLiveId(seller)).contains(reconnecting);
    }

    @Test
    void loadActiveLiveId_withoutAStartTime_losesToAStartedOne() {
        var seller = seedSeller();
        seedLive(seller, "LIVE", null);
        var started = seedLive(seller, "LIVE", BASE);

        assertThat(adapter.loadActiveLiveId(seller)).contains(started);
    }

    @Test
    void loadActiveLiveId_tieOnStartTime_breaksByIdDescending() {
        var seller = seedSeller();
        var a = seedLive(seller, "LIVE", BASE);
        var b = seedLive(seller, "LIVE", BASE);
        // uuid DESC compares as unsigned bytes: the canonical text sorts the same way.
        var highest = List.of(a, b).stream().max(Comparator.comparing(UUID::toString)).orElseThrow();

        assertThat(adapter.loadActiveLiveId(seller)).contains(highest);
    }

    @Test
    void loadActiveLiveId_withoutActiveLives_isEmpty() {
        var seller = seedSeller();
        seedLive(seller, "ENDED", BASE);
        seedLive(seller, "SCHEDULED", null);

        assertThat(adapter.loadActiveLiveId(seller)).isEmpty();
    }

    private UUID seedSeller() {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'Seller')
                """, userId, "seller-" + userId + "@test.com");
        return userId;
    }

    private UUID seedLive(UUID sellerId, String status, Instant startedAt) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lives (id, seller_id, title, status, peak_viewers, started_at)
                VALUES (?, ?, 'Live', ?, 0, ?)
                """, id, sellerId, status, startedAt == null ? null : Timestamp.from(startedAt));
        return id;
    }
}
