package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the paged, fixed-order seller queries behind {@code GET /api/lives?sellerId=&page=}
 * against a real PostgreSQL instance (Flyway-migrated). Every query is scoped to a seller created
 * here, and the default {@code @DataJpaTest} rollback leaves no committed rows.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(LivePersistenceAdapter.class)
class LivePersistenceAdapterSellerPageTest {

    @Autowired LivePersistenceAdapter adapter;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    private static final Instant BASE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private UUID sellerId;

    @BeforeEach
    void seed() {
        sellerId = seedSeller();
    }

    @Test
    void ended_mostRecentlyEndedFirst_tiesBrokenByIdDescending() {
        var oldest = persist(this::end);
        var newest = persist(this::end);
        var tiedA = persist(this::end);
        var tiedB = persist(this::end);
        flush();
        setTimes(oldest, null, BASE.minusSeconds(4000), BASE.minusSeconds(3000));
        setTimes(newest, null, BASE.minusSeconds(200), BASE.minusSeconds(100));
        setTimes(tiedA, null, BASE.minusSeconds(2500), BASE.minusSeconds(2000));
        setTimes(tiedB, null, BASE.minusSeconds(2600), BASE.minusSeconds(2000));
        var tieHigher = higherUuid(tiedA, tiedB);
        var tieLower = tieHigher == tiedA ? tiedB : tiedA;

        var page = adapter.loadBySellerIdAndStatus(sellerId, LiveStatus.ENDED, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(Live::getId)
                .containsExactly(newest, tieHigher, tieLower, oldest);
    }

    @Test
    void scheduled_soonestFirst_unscheduledLast() {
        var later = persist(live -> { });
        var sooner = persist(live -> { });
        var unscheduled = persist(live -> { });
        flush();
        setTimes(later, BASE.plusSeconds(7200), null, null);
        setTimes(sooner, BASE.plusSeconds(3600), null, null);

        var page = adapter.loadBySellerIdAndStatus(sellerId, LiveStatus.SCHEDULED, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(Live::getId)
                .containsExactly(sooner, later, unscheduled);
    }

    @Test
    void statusFilter_returnsOnlyThatStatus() {
        var ended = persist(this::end);
        persist(live -> { });
        persist(Live::start);
        flush();

        var page = adapter.loadBySellerIdAndStatus(sellerId, LiveStatus.ENDED, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(Live::getId).containsExactly(ended);
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    void anyStatus_mostRecentActivityFirst() {
        var endedLongAgo = persist(this::end);
        var onAir = persist(Live::start);
        var endedRecently = persist(this::end);
        flush();
        setTimes(endedLongAgo, null, BASE.minusSeconds(9000), BASE.minusSeconds(8000));
        setTimes(onAir, null, BASE.minusSeconds(60), null);
        setTimes(endedRecently, null, BASE.minusSeconds(900), BASE.minusSeconds(300));

        var page = adapter.loadBySellerId(sellerId, PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(Live::getId)
                .containsExactly(onAir, endedRecently, endedLongAgo);
    }

    @Test
    void pages_onlyTheSellersLives_withTotals() {
        var otherSeller = seedSeller();
        var first = persist(this::end);
        var second = persist(this::end);
        var third = persist(this::end);
        persistFor(otherSeller, this::end);
        flush();
        setTimes(first, null, BASE.minusSeconds(400), BASE.minusSeconds(300));
        setTimes(second, null, BASE.minusSeconds(500), BASE.minusSeconds(200));
        setTimes(third, null, BASE.minusSeconds(600), BASE.minusSeconds(100));

        var page = adapter.loadBySellerId(sellerId, PageRequest.of(1, 2));

        assertThat(page.getContent()).extracting(Live::getId).containsExactly(first);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getNumber()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(2);
    }

    @Test
    void clientSort_isIgnored_inFavourOfTheFixedOrder() {
        var older = persist(this::end);
        var newer = persist(this::end);
        flush();
        setTimes(older, null, BASE.minusSeconds(900), BASE.minusSeconds(800));
        setTimes(newer, null, BASE.minusSeconds(200), BASE.minusSeconds(100));

        var page = adapter.loadBySellerIdAndStatus(sellerId, LiveStatus.ENDED,
                PageRequest.of(0, 20, Sort.by(Sort.Order.asc("endedAt"))));

        assertThat(page.getContent()).extracting(Live::getId).containsExactly(newer, older);
    }

    private void end(Live live) {
        live.start();
        live.end();
    }

    private UUID persist(Consumer<Live> transition) {
        return persistFor(sellerId, transition);
    }

    private UUID persistFor(UUID seller, Consumer<Live> transition) {
        var live = Live.create(seller, "Live", null, null, 60);
        transition.accept(live);
        entityManager.persist(live);
        return live.getId();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private void setTimes(UUID liveId, Instant scheduledAt, Instant startedAt, Instant endedAt) {
        jdbc.update("UPDATE lives SET scheduled_at = ?, started_at = ?, ended_at = ? WHERE id = ?",
                ts(scheduledAt), ts(startedAt), ts(endedAt), liveId);
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    /** PostgreSQL orders UUIDs by unsigned bytes, which matches their hex string order. */
    private static UUID higherUuid(UUID a, UUID b) {
        return a.toString().compareTo(b.toString()) > 0 ? a : b;
    }

    private UUID seedSeller() {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Seller', 'Test')
                """, userId, "seller-" + userId + "@test.com");
        return userId;
    }
}
