package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveChatMessage;
import com.livecomerce.testsupport.PostgresDataJpaTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chat message dedupe against the real (Flyway-migrated) PostgreSQL schema: a redelivered message
 * (same provider message id, column {@code provider_msg_id}) is skipped by {@code ON CONFLICT DO NOTHING}
 * without failing the surrounding transaction.
 * Default {@code @DataJpaTest} rollback leaves no committed rows.
 */
@PostgresDataJpaTest
@Import(LiveChatMessagePersistenceAdapter.class)
class LiveChatMessageDedupeTest {

    @Autowired LiveChatMessagePersistenceAdapter adapter;
    @Autowired EntityManager                     entityManager;
    @Autowired JdbcTemplate                      jdbc;

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-11-20T10:00:00Z");

    private Live live;

    @BeforeEach
    void seed() {
        var sellerId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Seller', 'Test')
                """, sellerId, "seller-" + sellerId + "@test.com");
        live = Live.create(sellerId, "Live", null, null, 60);
        live.start();
        entityManager.persist(live);
        entityManager.flush();
    }

    @Test
    void saveIfAbsent_duplicateProviderMsgId_isSkippedWithoutError() {
        var msgId = "ivs-" + UUID.randomUUID();
        var first = LiveChatMessage.create(live, msgId, UUID.randomUUID(), "alice", "hi", T0);
        var redelivered = LiveChatMessage.create(live, msgId, first.getUserId(), "alice", "hi", T0);

        assertThat(adapter.saveIfAbsent(first)).isTrue();
        assertThat(adapter.saveIfAbsent(redelivered)).isFalse();

        assertThat(adapter.existsByProviderMsgId(msgId)).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM live_chat_messages WHERE provider_msg_id = ?", Integer.class, msgId))
                .isEqualTo(1);
        // The transaction is still usable after the skipped duplicate.
        assertThat(adapter.findByLiveIdLatest(live.getId(), 10))
                .extracting(LiveChatMessage::getProviderMsgId).containsExactly(msgId);
    }

    @Test
    void schema_dedupesOnAProviderNeutralUniqueConstraint() {
        assertThat(jdbc.queryForList("""
                SELECT tc.constraint_name
                FROM information_schema.table_constraints tc
                JOIN information_schema.constraint_column_usage ccu
                  ON ccu.constraint_name = tc.constraint_name
                WHERE tc.table_name = 'live_chat_messages'
                  AND tc.constraint_type = 'UNIQUE'
                  AND ccu.column_name = 'provider_msg_id'
                """, String.class))
                .containsExactly("uq_live_chat_provider_msg");
    }

    @Test
    void schema_hasNoLegacyAgoraColumns() {
        assertThat(jdbc.queryForList("""
                SELECT table_name || '.' || column_name
                FROM information_schema.columns
                WHERE (table_name = 'lives' AND column_name IN ('agora_channel_id', 'stream_token'))
                   OR (table_name = 'live_chat_messages' AND column_name = 'agora_msg_id')
                """, String.class))
                .isEmpty();
    }
}
