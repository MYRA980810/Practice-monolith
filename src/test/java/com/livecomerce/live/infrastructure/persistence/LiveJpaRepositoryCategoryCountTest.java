package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Exercises the JPQL of {@link LiveJpaRepository#countByStatusGroupedByCategory} and
 * {@link LiveJpaRepository#countUpcomingGroupedByCategory} (plus the upcoming list queries'
 * no-show cutoff) against a real PostgreSQL instance
 * (Flyway-migrated). The queries are global (not scoped to a seller or store), so pre-existing
 * LIVE rows are ended and SCHEDULED rows cancelled inside the test transaction; default
 * {@code @DataJpaTest} rollback restores them and leaves no committed rows.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class LiveJpaRepositoryCategoryCountTest {

    @Autowired LiveJpaRepository repository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    private static final Instant IN_ONE_HOUR = Instant.now().plus(1, ChronoUnit.HOURS);
    /** No-show cutoff: lives scheduled before it are overdue and leave the upcoming feed. */
    private static final Instant CUTOFF = Instant.now().minus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

    private UUID sellerId;

    @BeforeEach
    void isolateFromExistingLives() {
        jdbc.update("UPDATE lives SET status = 'ENDED' WHERE status = 'LIVE'");
        jdbc.update("UPDATE lives SET status = 'CANCELLED' WHERE status = 'SCHEDULED'");
        sellerId = seedSeller();
    }

    @Test
    void countsOnlyLiveStatus() {
        var categoryId = seedCategory();

        persist(categoryId, Live::start);
        persist(categoryId, live -> { });
        persist(categoryId, live -> { live.start(); live.beginReconnecting(); });
        persist(categoryId, live -> { live.start(); live.end(); });
        persist(categoryId, Live::cancel);
        flushAndClear();

        var rows = repository.countByStatusGroupedByCategory(LiveStatus.LIVE);

        assertThat(rows).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(tuple(categoryId, 1L));
    }

    @Test
    void excludesLivesWithoutCategory() {
        persist(null, Live::start);
        flushAndClear();

        var rows = repository.countByStatusGroupedByCategory(LiveStatus.LIVE);

        assertThat(rows).isEmpty();
    }

    @Test
    void ordersByCountDescendingThenCategoryIdAscending() {
        var busiest = seedCategory();
        var tiedA = seedCategory();
        var tiedB = seedCategory();
        // PostgreSQL orders UUIDs by unsigned bytes, which matches their hex string order
        // (UUID.compareTo uses signed longs and can disagree).
        var lower = tiedA.toString().compareTo(tiedB.toString()) < 0 ? tiedA : tiedB;
        var higher = lower == tiedA ? tiedB : tiedA;

        persist(busiest, Live::start);
        persist(busiest, Live::start);
        persist(busiest, Live::start);
        persist(higher, Live::start);
        persist(lower, Live::start);
        flushAndClear();

        var rows = repository.countByStatusGroupedByCategory(LiveStatus.LIVE);

        assertThat(rows).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(
                        tuple(busiest, 3L),
                        tuple(lower, 1L),
                        tuple(higher, 1L));
    }

    @Test
    void returnsEmptyWhenNoLiveLives() {
        var rows = repository.countByStatusGroupedByCategory(LiveStatus.LIVE);

        assertThat(rows).isEmpty();
    }

    @Test
    void countsMatchCategoryFilteredFeedTotals() {
        var cat1 = seedCategory();
        var cat2 = seedCategory();

        persist(cat1, Live::start);
        persist(cat1, Live::start);
        persist(cat1, live -> { live.start(); live.beginReconnecting(); });
        persist(cat2, Live::start);
        persist(cat2, live -> { });
        flushAndClear();

        var rows = repository.countByStatusGroupedByCategory(LiveStatus.LIVE);

        assertThat(rows).hasSize(2);
        for (var row : rows) {
            var categoryId = (UUID) row[0];
            var feedTotal = repository.findByStatusAndCategoryId(LiveStatus.LIVE, categoryId, PageRequest.of(0, 20))
                    .getTotalElements();
            assertThat(((Number) row[1]).longValue()).isEqualTo(feedTotal);
        }
    }

    // ── Upcoming ─────────────────────────────────────────────────────────────

    @Test
    void upcoming_countsOnlyScheduledWithScheduledAt() {
        var categoryId = seedCategory();

        persistScheduled(categoryId, IN_ONE_HOUR, live -> { });
        persistScheduled(categoryId, null, live -> { });
        persistScheduled(categoryId, IN_ONE_HOUR, Live::start);
        persistScheduled(categoryId, IN_ONE_HOUR, live -> { live.start(); live.end(); });
        persistScheduled(categoryId, IN_ONE_HOUR, Live::cancel);
        flushAndClear();

        var rows = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(rows).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(tuple(categoryId, 1L));
    }

    @Test
    void upcoming_excludesLivesWithoutCategory() {
        persistScheduled(null, IN_ONE_HOUR, live -> { });
        flushAndClear();

        var rows = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(rows).isEmpty();
    }

    @Test
    void upcoming_ordersByCountDescendingThenCategoryIdAscending() {
        var busiest = seedCategory();
        var tiedA = seedCategory();
        var tiedB = seedCategory();
        var lower = tiedA.toString().compareTo(tiedB.toString()) < 0 ? tiedA : tiedB;
        var higher = lower == tiedA ? tiedB : tiedA;

        persistScheduled(busiest, IN_ONE_HOUR, live -> { });
        persistScheduled(busiest, IN_ONE_HOUR, live -> { });
        persistScheduled(higher, IN_ONE_HOUR, live -> { });
        persistScheduled(lower, IN_ONE_HOUR, live -> { });
        flushAndClear();

        var rows = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(rows).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(
                        tuple(busiest, 2L),
                        tuple(lower, 1L),
                        tuple(higher, 1L));
    }

    @Test
    void upcoming_countsMatchCategoryFilteredUpcomingFeedTotals() {
        var cat1 = seedCategory();
        var cat2 = seedCategory();

        persistScheduled(cat1, IN_ONE_HOUR, live -> { });
        persistScheduled(cat1, IN_ONE_HOUR, live -> { });
        persistScheduled(cat1, null, live -> { });
        persistScheduled(cat2, IN_ONE_HOUR, live -> { });
        persistScheduled(cat2, IN_ONE_HOUR, Live::start);
        flushAndClear();

        var rows = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(rows).hasSize(2);
        for (var row : rows) {
            var categoryId = (UUID) row[0];
            var feedTotal = repository.findByStatusAndCategoryIdAndScheduledAtGreaterThanEqual(
                            LiveStatus.SCHEDULED, categoryId, CUTOFF, PageRequest.of(0, 20))
                    .getTotalElements();
            assertThat(((Number) row[1]).longValue()).isEqualTo(feedTotal);
        }
    }

    // ── Upcoming no-show cutoff ──────────────────────────────────────────────

    @Test
    void upcoming_excludesLivesScheduledBeforeCutoff_includesAtOrAfter() {
        var categoryId = seedCategory();
        var overdue = persistScheduled(categoryId, CUTOFF.minusSeconds(1), live -> { });
        var atCutoff = persistScheduled(categoryId, CUTOFF, live -> { });
        var future = persistScheduled(categoryId, IN_ONE_HOUR, live -> { });
        flushAndClear();

        var all = repository.findByStatusAndScheduledAtGreaterThanEqual(
                LiveStatus.SCHEDULED, CUTOFF, PageRequest.of(0, 100));
        var byCategory = repository.findByStatusAndCategoryIdAndScheduledAtGreaterThanEqual(
                LiveStatus.SCHEDULED, categoryId, CUTOFF, PageRequest.of(0, 100));
        var counts = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(all.getContent()).extracting(Live::getId)
                .contains(atCutoff, future).doesNotContain(overdue);
        assertThat(byCategory.getContent()).extracting(Live::getId)
                .containsExactlyInAnyOrder(atCutoff, future);
        assertThat(counts).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(tuple(categoryId, 2L));
    }

    @Test
    void upcoming_withCutoff_stillExcludesNonScheduledAndUnscheduled() {
        var categoryId = seedCategory();
        var scheduled = persistScheduled(categoryId, IN_ONE_HOUR, live -> { });
        var unscheduled = persistScheduled(categoryId, null, live -> { });
        var started = persistScheduled(categoryId, IN_ONE_HOUR, Live::start);
        var cancelled = persistScheduled(categoryId, IN_ONE_HOUR, Live::cancel);
        flushAndClear();

        var all = repository.findByStatusAndScheduledAtGreaterThanEqual(
                LiveStatus.SCHEDULED, CUTOFF, PageRequest.of(0, 100));
        var byCategory = repository.findByStatusAndCategoryIdAndScheduledAtGreaterThanEqual(
                LiveStatus.SCHEDULED, categoryId, CUTOFF, PageRequest.of(0, 100));
        var counts = repository.countUpcomingGroupedByCategory(CUTOFF);

        assertThat(all.getContent()).extracting(Live::getId)
                .contains(scheduled).doesNotContain(unscheduled, started, cancelled);
        assertThat(byCategory.getContent()).extracting(Live::getId).containsExactly(scheduled);
        assertThat(counts).extracting(r -> r[0], r -> ((Number) r[1]).longValue())
                .containsExactly(tuple(categoryId, 1L));
    }

    private void persist(UUID categoryId, Consumer<Live> transition) {
        persistScheduled(categoryId, null, transition);
    }

    private UUID persistScheduled(UUID categoryId, Instant scheduledAt, Consumer<Live> transition) {
        var live = Live.create(sellerId, "Live", null, scheduledAt, 60, categoryId);
        transition.accept(live);
        entityManager.persist(live);
        return live.getId();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private UUID seedSeller() {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Seller', 'Test')
                """, userId, "seller-" + userId + "@test.com");
        return userId;
    }

    private UUID seedCategory() {
        var categoryId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO categories (id, name, slug)
                VALUES (?, 'Test Category', ?)
                """, categoryId, "test-category-" + categoryId);
        return categoryId;
    }
}
