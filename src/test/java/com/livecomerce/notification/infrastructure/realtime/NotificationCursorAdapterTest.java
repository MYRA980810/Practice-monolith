package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import com.livecomerce.testsupport.PostgresDataJpaTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code maxSeq} against the real (Flyway-migrated) schema: the user's highest seq, never another user's. */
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
