package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.Live;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the no-show port methods of {@link LivePersistenceAdapter} against a real PostgreSQL
 * instance (Flyway-migrated). {@code loadOverdueScheduled} is global, so pre-existing SCHEDULED
 * rows are cancelled inside the test transaction; default {@code @DataJpaTest} rollback restores
 * them and leaves no committed rows.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(LivePersistenceAdapter.class)
class LivePersistenceAdapterNoShowTest {

    @Autowired LivePersistenceAdapter adapter;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    private static final Instant NOW    = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private static final Instant CUTOFF = NOW.minus(15, ChronoUnit.MINUTES);

    private UUID sellerId;

    @BeforeEach
    void isolateFromExistingLives() {
        jdbc.update("UPDATE lives SET status = 'CANCELLED' WHERE status = 'SCHEDULED'");
        sellerId = seedSeller();
    }

    // ── markNoShowIfStillScheduled ───────────────────────────────────────────

    @Test
    void markNoShow_overdueScheduled_cancelsWithNoShowReason() {
        var id = persist(CUTOFF.minusSeconds(1), live -> { });
        var versionBefore = version(id);
        flushAndClear();

        var marked = adapter.markNoShowIfStillScheduled(id, CUTOFF, NOW);

        assertThat(marked).isTrue();
        var row = jdbc.queryForMap(
                "SELECT status, cancellation_reason, version FROM lives WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("cancellation_reason")).isEqualTo("NO_SHOW");
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(versionBefore + 1);
    }

    @Test
    void markNoShow_liveAlreadyStarted_returnsFalseAndLeavesItLive() {
        var id = persist(CUTOFF.minusSeconds(1), Live::start);
        flushAndClear();

        var marked = adapter.markNoShowIfStillScheduled(id, CUTOFF, NOW);

        assertThat(marked).isFalse();
        assertThat(status(id)).isEqualTo("LIVE");
    }

    @Test
    void markNoShow_alreadyCancelledBySeller_returnsFalseAndKeepsSellerReason() {
        var id = persist(CUTOFF.minusSeconds(1), Live::cancel);
        flushAndClear();

        var marked = adapter.markNoShowIfStillScheduled(id, CUTOFF, NOW);

        assertThat(marked).isFalse();
        assertThat(jdbc.queryForObject("SELECT cancellation_reason FROM lives WHERE id = ?", String.class, id))
                .isEqualTo("SELLER");
    }

    @Test
    void markNoShow_notYetOverdue_returnsFalse() {
        var atCutoff = persist(CUTOFF, live -> { });
        var future   = persist(NOW.plus(1, ChronoUnit.HOURS), live -> { });
        flushAndClear();

        assertThat(adapter.markNoShowIfStillScheduled(atCutoff, CUTOFF, NOW)).isFalse();
        assertThat(adapter.markNoShowIfStillScheduled(future, CUTOFF, NOW)).isFalse();
        assertThat(status(atCutoff)).isEqualTo("SCHEDULED");
        assertThat(status(future)).isEqualTo("SCHEDULED");
    }

    // ── loadOverdueScheduled ─────────────────────────────────────────────────

    @Test
    void loadOverdue_returnsOnlyScheduledBeforeCutoff_oldestFirst() {
        var older    = persist(CUTOFF.minus(2, ChronoUnit.HOURS), live -> { });
        var newer    = persist(CUTOFF.minusSeconds(1), live -> { });
        var atCutoff = persist(CUTOFF, live -> { });
        var future   = persist(NOW.plus(1, ChronoUnit.HOURS), live -> { });
        var noDate   = persist(null, live -> { });
        var started  = persist(CUTOFF.minus(1, ChronoUnit.HOURS), Live::start);
        var cancelled = persist(CUTOFF.minus(1, ChronoUnit.HOURS), Live::cancel);
        flushAndClear();

        var overdue = adapter.loadOverdueScheduled(CUTOFF, 100);

        assertThat(overdue).extracting(Live::getId).containsExactly(older, newer);
        assertThat(overdue).extracting(Live::getId)
                .doesNotContain(atCutoff, future, noDate, started, cancelled);
    }

    @Test
    void loadOverdue_respectsTheLimit() {
        var first  = persist(CUTOFF.minus(3, ChronoUnit.HOURS), live -> { });
        var second = persist(CUTOFF.minus(2, ChronoUnit.HOURS), live -> { });
        persist(CUTOFF.minus(1, ChronoUnit.HOURS), live -> { });
        flushAndClear();

        var overdue = adapter.loadOverdueScheduled(CUTOFF, 2);

        assertThat(overdue).extracting(Live::getId).containsExactly(first, second);
    }

    private UUID persist(Instant scheduledAt, Consumer<Live> transition) {
        var live = Live.create(sellerId, "Live", null, scheduledAt, 60);
        transition.accept(live);
        entityManager.persist(live);
        return live.getId();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private long version(UUID id) {
        entityManager.flush();
        return jdbc.queryForObject("SELECT version FROM lives WHERE id = ?", Long.class, id);
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM lives WHERE id = ?", String.class, id);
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
