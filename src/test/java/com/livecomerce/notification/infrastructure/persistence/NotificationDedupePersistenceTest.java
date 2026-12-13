package com.livecomerce.notification.infrastructure.persistence;

import com.livecomerce.notification.domain.Notification;
import com.livecomerce.testsupport.PostgresDataJpaTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code saveIfAbsent} against the real (Flyway-migrated) PostgreSQL schema: the native
 * {@code INSERT ... ON CONFLICT DO NOTHING} dedupes by {@code dedupe_key}, the identity still
 * assigns {@code seq}, and the row maps back through JPA like any other notification.
 */
@PostgresDataJpaTest
@Import(NotificationPersistenceAdapter.class)
class NotificationDedupePersistenceTest {

    @Autowired NotificationPersistenceAdapter adapter;
    @Autowired EntityManager                  entityManager;
    @Autowired JdbcTemplate                   jdbc;

    @Test
    void saveIfAbsent_sameDedupeKeyTwice_insertsOneRow() {
        var userId = seedUser();
        var key    = "order-confirmed:" + UUID.randomUUID();

        var first  = adapter.saveIfAbsent(deduplicated(userId, key));
        var second = adapter.saveIfAbsent(deduplicated(userId, key));

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE dedupe_key = ?", Long.class, key)).isEqualTo(1);
    }

    @Test
    void saveIfAbsent_differentDedupeKeys_insertsBoth() {
        var userId = seedUser();

        assertThat(adapter.saveIfAbsent(deduplicated(userId, "order-confirmed:" + UUID.randomUUID()))).isTrue();
        assertThat(adapter.saveIfAbsent(deduplicated(userId, "order-confirmed:" + UUID.randomUUID()))).isTrue();

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ?", Long.class, userId)).isEqualTo(2);
    }

    @Test
    void saveIfAbsent_assignsSeqAndMapsBackThroughJpa() {
        var userId = seedUser();
        var before = adapter.save(Notification.create(userId, "live-started", null, Map.of("type", "live-started")));
        entityManager.flush();

        adapter.saveIfAbsent(deduplicated(userId, "order-confirmed:" + UUID.randomUUID()));
        entityManager.clear();

        var page = adapter.loadByUserId(userId, PageRequest.of(0, 20, Sort.by("seq").descending()));
        assertThat(page.getContent()).hasSize(2);
        var inserted = page.getContent().get(0);
        assertThat(inserted.getSeq()).isGreaterThan(before.getSeq());
        assertThat(inserted.getType()).isEqualTo("order-confirmed");
        assertThat(inserted.isRead()).isFalse();
        assertThat(inserted.getCreatedAt()).isNotNull();
        assertThat(inserted.getPayload())
                .containsEntry("type", "order-confirmed")
                .containsEntry("quantity", 2);
        assertThat(new BigDecimal(inserted.getPayload().get("totalAmount").toString()))
                .isEqualByComparingTo("398.00");
    }

    @Test
    void saveIfAbsent_withoutDedupeKey_isRejected() {
        var userId = seedUser();

        assertThatThrownBy(() -> adapter.saveIfAbsent(
                Notification.create(userId, "live-started", null, Map.of("type", "live-started"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Notification deduplicated(UUID userId, String key) {
        return Notification.createDeduplicated(userId, "order-confirmed", null,
                Map.of("type", "order-confirmed", "quantity", 2, "totalAmount", new BigDecimal("398.00")), key);
    }

    private UUID seedUser() {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'User')
                """, id, "notification-dedupe-" + id + "@test.com");
        return id;
    }
}
