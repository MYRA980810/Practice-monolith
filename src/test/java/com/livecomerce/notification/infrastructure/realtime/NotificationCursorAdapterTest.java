package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.testsupport.PostgresDataJpaTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code maxSeq} and {@code loadForReplay} against the real (Flyway-migrated) schema: only the user's
 * rows, the new ones after the cursor (bounded, flagging {@code truncated}) plus the overlap window
 * below it (contract 3.5, D2/D3).
 */
@PostgresDataJpaTest
class NotificationCursorAdapterTest {

    /** The persistence adapter is package-private: pick both adapters up by scanning. */
    @TestConfiguration
    @ComponentScan(basePackages = "com.livecomerce.notification.infrastructure",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = ".*\\.(NotificationPersistenceAdapter|NotificationCursorAdapter)"))
    static class Adapters {
    }

    @Autowired NotificationCursorAdapter adapter;
    @Autowired SaveNotificationPort      savePort;
    @Autowired EntityManager             entityManager;
    @Autowired JdbcTemplate              jdbc;
    @Autowired DataSource                dataSource;

    private static final OffsetDateTime T0 = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);

    @Test
    void maxSeq_isTheHighestSeqOfThatUserOnly() {
        var user  = seedUser();
        var other = seedUser();
        savePort.save(notification(user));
        var latest = savePort.save(notification(user));
        var othersLatest = savePort.save(notification(other));
        entityManager.flush();

        assertThat(adapter.maxSeq(user)).isEqualTo(latest.getSeq());
        assertThat(othersLatest.getSeq()).isGreaterThan(latest.getSeq());
    }

    @Test
    void maxSeq_withoutNotifications_isZero() {
        assertThat(adapter.maxSeq(seedUser())).isZero();
    }

    // --- loadForReplay: rows after the cursor ---

    @Test
    void loadForReplay_returnsTheUsersRowsAfterTheCursor_inAscendingSeqOrder() {
        var user = seedUser();
        long cursor = insert(user, T0);
        long first  = insert(user, T0.plusSeconds(1));
        long second = insert(user, T0.plusSeconds(2));
        long third  = insert(user, T0.plusSeconds(3));

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(seqs(page.notices())).containsSubsequence(first, second, third);
        assertThat(seqs(page.notices())).isSorted();
        assertThat(page.truncated()).isFalse();
    }

    @Test
    void loadForReplay_mapsEveryEnvelopeField() {
        var user = seedUser();
        var saved = savePort.save(Notification.create(user, "live-started", null,
                Map.of("type", "live-started", "title", "Shoes")));
        entityManager.flush();

        var notice = adapter.loadForReplay(user, 0L, 100).notices().getFirst();

        assertThat(notice.userId()).isEqualTo(user);
        assertThat(notice.id()).isEqualTo(saved.getId());
        assertThat(notice.seq()).isEqualTo(saved.getSeq());
        assertThat(notice.type()).isEqualTo("live-started");
        assertThat(notice.liveId()).isNull();
        assertThat(notice.createdAt().toInstant()).isEqualTo(saved.getCreatedAt().toInstant());
        assertThat(notice.read()).isFalse();
        assertThat(notice.payload()).containsEntry("title", "Shoes");
    }

    /** D2: at most {@code limit} new rows, the oldest after the cursor; the extra one only flags truncated. */
    @Test
    void loadForReplay_overTheLimit_returnsTheOldestLimitRows_andIsTruncated() {
        var user = seedUser();
        long cursor = insert(user, T0.minusMinutes(10));
        insertMany(user, 101, T0);

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(page.truncated()).isTrue();
        var newOnes = page.notices().stream().filter(n -> n.seq() > cursor).toList();
        assertThat(newOnes).hasSize(100);
        assertThat(seqs(newOnes)).isSorted();
        assertThat(seqs(newOnes).getLast()).isLessThan(maxSeq(user));
    }

    @Test
    void loadForReplay_exactlyAtTheLimit_isNotTruncated() {
        var user = seedUser();
        long cursor = insert(user, T0.minusMinutes(10));
        insertMany(user, 100, T0);

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(page.truncated()).isFalse();
        assertThat(page.notices().stream().filter(n -> n.seq() > cursor)).hasSize(100);
    }

    /** Overlap rows below the cursor never count towards the limit nor the truncated flag. */
    @Test
    void loadForReplay_overlapRows_doNotCountTowardsTruncated() {
        var user = seedUser();
        insert(user, T0.minusSeconds(5));
        long cursor = insert(user, T0);
        insertMany(user, 2, T0.plusSeconds(1));

        var page = adapter.loadForReplay(user, cursor, 2);

        assertThat(page.truncated()).isFalse();
        assertThat(page.notices()).hasSize(4);
        assertThat(seqs(page.notices())).isSorted();
    }

    // --- loadForReplay: the overlap window below the cursor (D3) ---

    /** Rows within the last 50 seqs below the cursor are replayed again, however old. */
    @Test
    void loadForReplay_includesRowsWithin50SeqsBelowTheCursor_evenOutsideThe30sWindow() {
        var user = seedUser();
        long old    = insert(user, T0.minusMinutes(5));
        long cursor = insert(user, T0);

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(seqs(page.notices())).containsExactly(old, cursor);
    }

    /** Rows more than 50 seqs below the cursor are replayed again only within the 30 s before the cursor row. */
    @Test
    void loadForReplay_includesRowsCreatedWithin30sBeforeTheCursorRow_evenMoreThan50SeqsBelow() {
        var user  = seedUser();
        var other = seedUser();
        long tooOld = insert(user, T0.minusSeconds(31));
        long recent = insert(user, T0.minusSeconds(29));
        insertMany(other, 55, T0);
        long cursor = insert(user, T0);

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(cursor - recent).isGreaterThan(50);
        assertThat(seqs(page.notices())).containsExactly(recent, cursor).doesNotContain(tooOld);
    }

    /** The cursor row is gone: no time window, only the seq branch. */
    @Test
    void loadForReplay_cursorRowMissing_usesOnlyTheSeqBranch() {
        var user  = seedUser();
        var other = seedUser();
        long recentButFar = insert(user, T0.minusSeconds(5));
        insertMany(other, 55, T0);
        long nearBelow = insert(user, T0);
        long cursor = insert(user, T0);
        long after  = insert(user, T0.plusSeconds(1));
        jdbc.update("DELETE FROM notifications WHERE seq = ?", cursor);

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(seqs(page.notices())).containsExactly(nearBelow, after).doesNotContain(recentButFar);
    }

    /**
     * A client-supplied cursor pointing at another user's row behaves as a missing cursor row: that
     * row's created_at never anchors the caller's 30 s window.
     */
    @Test
    void loadForReplay_cursorOnAnotherUsersRow_usesOnlyTheSeqBranch() {
        var user  = seedUser();
        var other = seedUser();
        long recentButFar = insert(user, T0.minusSeconds(5));
        insertMany(other, 55, T0);
        long nearBelow = insert(user, T0);
        long othersRow = insert(other, T0);

        var page = adapter.loadForReplay(user, othersRow, 100);

        assertThat(seqs(page.notices())).containsExactly(nearBelow).doesNotContain(recentButFar);
    }

    /** The overlap window is capped at {@code limit} rows, the closest below the cursor, and never truncates. */
    @Test
    void loadForReplay_overlapWindowOverTheLimit_keepsTheLimitHighestSeqsAtOrBelowTheCursor() {
        var user = seedUser();
        insertMany(user, 4, T0.minusSeconds(5));
        long cursor = insert(user, T0);
        var expected = jdbc.queryForList("""
                SELECT seq FROM notifications WHERE user_id = ? AND seq <= ? ORDER BY seq DESC LIMIT 3
                """, Long.class, user, cursor).reversed();

        var page = adapter.loadForReplay(user, cursor, 3);

        assertThat(seqs(page.notices())).containsExactlyElementsOf(expected).endsWith(cursor);
        assertThat(page.truncated()).isFalse();
    }

    /** The overlap and the new rows are deduplicated by id and never include another user's rows. */
    @Test
    void loadForReplay_neverReturnsAnotherUsersRows_andHasNoDuplicates() {
        var user  = seedUser();
        var other = seedUser();
        insert(other, T0.minusSeconds(2));
        long below = insert(user, T0.minusSeconds(1));
        insert(other, T0.minusSeconds(1));
        long cursor = insert(user, T0);
        insert(other, T0.plusSeconds(1));
        long after = insert(user, T0.plusSeconds(1));

        var page = adapter.loadForReplay(user, cursor, 100);

        assertThat(page.notices()).allSatisfy(n -> assertThat(n.userId()).isEqualTo(user));
        assertThat(seqs(page.notices())).containsExactly(below, cursor, after);
        assertThat(page.notices().stream().map(PersonalNotice::id)).doesNotHaveDuplicates();
    }

    @Test
    void loadForReplay_userWithoutNotifications_isEmptyAndNotTruncated() {
        var page = adapter.loadForReplay(seedUser(), 0L, 100);

        assertThat(page.notices()).isEmpty();
        assertThat(page.truncated()).isFalse();
    }

    /**
     * R6, the known gap of contract 3.5: seq is assigned at INSERT, so 11 can commit (and reach the
     * client, whose cursor becomes n11) before 10. Replaying only {@code seq > 11} would skip 10 for
     * good; the overlap window brings it back. Runs outside the test transaction, on two real ones.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void loadForReplay_rowCommittedAfterAHigherSeq_isReplayedByTheOverlapWindow() throws SQLException {
        var user = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'BUYER', 'Test', 'User')
                """, user, "notification-gap-" + user + "@test.com");
        try (var first = dataSource.getConnection(); var second = dataSource.getConnection()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            long ten    = insertOn(first, user);
            long eleven = insertOn(second, user);
            assertThat(eleven).isGreaterThan(ten);

            second.commit();
            // The client got eleven live and disconnected: its cursor is n<eleven>. Then ten commits.
            assertThat(seqs(adapter.loadForReplay(user, eleven, 100).notices())).doesNotContain(ten);
            first.commit();

            var page = adapter.loadForReplay(user, eleven, 100);

            assertThat(seqs(page.notices())).containsExactly(ten, eleven);
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", user);
        }
    }

    private static long insertOn(Connection connection, UUID user) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO notifications (id, user_id, type, payload, created_at)
                VALUES (?, ?, 'live-started', '{"type":"live-started"}'::jsonb, now())
                RETURNING seq
                """)) {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, user);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private long insert(UUID user, OffsetDateTime createdAt) {
        return jdbc.queryForObject("""
                INSERT INTO notifications (id, user_id, type, payload, created_at)
                VALUES (?, ?, 'live-started', '{"type":"live-started"}'::jsonb, ?)
                RETURNING seq
                """, Long.class, UUID.randomUUID(), user, createdAt);
    }

    private void insertMany(UUID user, int count, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO notifications (id, user_id, type, payload, created_at)
                SELECT gen_random_uuid(), ?, 'live-started', '{"type":"live-started"}'::jsonb, ?
                  FROM generate_series(1, ?)
                """, user, createdAt, count);
    }

    private long maxSeq(UUID user) {
        return jdbc.queryForObject("SELECT max(seq) FROM notifications WHERE user_id = ?", Long.class, user);
    }

    private static List<Long> seqs(List<PersonalNotice> notices) {
        return notices.stream().map(PersonalNotice::seq).toList();
    }

    private static Notification notification(UUID userId) {
        return Notification.create(userId, "live-started", null, Map.of("type", "live-started"));
    }

    private UUID seedUser() {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'BUYER', 'Test', 'User')
                """, id, "notification-cursor-" + id + "@test.com");
        return id;
    }
}
