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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against the real (Flyway-migrated) PostgreSQL schema: the database assigns {@code seq} on
 * insert and Hibernate reads it back into the entity, even though the id is assigned by the JVM.
 */
@PostgresDataJpaTest
@Import(NotificationPersistenceAdapter.class)
class NotificationSeqPersistenceTest {

    @Autowired NotificationPersistenceAdapter adapter;
    @Autowired EntityManager                  entityManager;
    @Autowired JdbcTemplate                   jdbc;

    @Test
    void save_assignsAStrictlyIncreasingSeq_readBackIntoTheEntity() {
        var userId = seedUser();

        var first  = adapter.save(notification(userId));
        var second = adapter.save(notification(userId));
        var third  = adapter.save(notification(userId));
        entityManager.flush();

        assertThat(first.getSeq()).isNotNull();
        assertThat(second.getSeq()).isGreaterThan(first.getSeq());
        assertThat(third.getSeq()).isGreaterThan(second.getSeq());

        var stored = jdbc.queryForObject("SELECT seq FROM notifications WHERE id = ?", Long.class, third.getId());
        assertThat(stored).isEqualTo(third.getSeq());
    }

    @Test
    void loadByUserId_stillPagesByCreatedAt_andExposesSeq() {
        var userId = seedUser();
        adapter.save(notification(userId));
        adapter.save(notification(userId));
        entityManager.flush();
        entityManager.clear();

        var page = adapter.loadByUserId(userId, PageRequest.of(0, 20, Sort.by("createdAt").descending()));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).allSatisfy(n -> assertThat(n.getSeq()).isNotNull());
    }

    private static Notification notification(UUID userId) {
        return Notification.create(userId, "live-started", null, Map.of("type", "live-started"));
    }

    private UUID seedUser() {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'BUYER', 'Test', 'User')
                """, id, "notification-seq-" + id + "@test.com");
        return id;
    }
}
