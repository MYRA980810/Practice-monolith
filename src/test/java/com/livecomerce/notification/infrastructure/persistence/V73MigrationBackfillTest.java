package com.livecomerce.notification.infrastructure.persistence;

import com.livecomerce.testsupport.PostgresDataJpaTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real V73 against the shared PostgreSQL container: Flyway migrates a fresh, throwaway
 * schema to V72, the test seeds notifications whose physical order differs from their
 * {@code created_at} order, then Flyway applies V73 and the backfilled {@code seq} is checked.
 */
@PostgresDataJpaTest
class V73MigrationBackfillTest {

    @Autowired PostgreSQLContainer<?> postgres;

    private final String schema = "v73_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    @AfterEach
    void dropSchema() throws SQLException {
        try (Connection c = connect(); Statement st = c.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    void backfill_numbersExistingRowsByCreatedAt_andNewInsertsContinueAfterTheMax() throws Exception {
        flyway("72").migrate();
        var newest = UUID.randomUUID();
        var oldest = UUID.randomUUID();
        var middle = UUID.randomUUID();
        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            exec(c, "ALTER TABLE notifications DROP CONSTRAINT notifications_user_id_fkey");
            // Inserted out of created_at order on purpose.
            insert(c, newest, "2026-12-03T10:00:00Z");
            insert(c, oldest, "2026-12-01T10:00:00Z");
            insert(c, middle, "2026-12-02T10:00:00Z");
        }

        flyway("73").migrate();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            assertThat(seqsByCreatedAt(c)).containsExactly(1L, 2L, 3L);
            assertThat(seqOf(c, oldest)).isEqualTo(1L);
            assertThat(seqOf(c, middle)).isEqualTo(2L);
            assertThat(seqOf(c, newest)).isEqualTo(3L);

            var fresh = UUID.randomUUID();
            insert(c, fresh, "2026-11-01T10:00:00Z");
            assertThat(seqOf(c, fresh)).isEqualTo(4L);
        }
    }

    @Test
    void migration_onAnEmptyTable_startsTheSequenceAtOne() throws Exception {
        flyway("73").migrate();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            exec(c, "ALTER TABLE notifications DROP CONSTRAINT notifications_user_id_fkey");
            var fresh = UUID.randomUUID();
            insert(c, fresh, "2026-12-01T10:00:00Z");
            assertThat(seqOf(c, fresh)).isEqualTo(1L);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .createSchemas(true)
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static void insert(Connection c, UUID id, String createdAt) throws SQLException {
        try (var ps = c.prepareStatement("""
                INSERT INTO notifications (id, user_id, type, created_at)
                VALUES (?, ?, 'live-started', ?::timestamptz)
                """)) {
            ps.setObject(1, id);
            ps.setObject(2, UUID.randomUUID());
            ps.setString(3, createdAt);
            ps.executeUpdate();
        }
    }

    private static long seqOf(Connection c, UUID id) throws SQLException {
        try (var ps = c.prepareStatement("SELECT seq FROM notifications WHERE id = ?")) {
            ps.setObject(1, id);
            try (var rs = ps.executeQuery()) {
                assertThat(rs.next()).as("notification %s", id).isTrue();
                return rs.getLong(1);
            }
        }
    }

    private static List<Long> seqsByCreatedAt(Connection c) throws SQLException {
        var seqs = new ArrayList<Long>();
        try (Statement st = c.createStatement();
             var rs = st.executeQuery("SELECT seq FROM notifications ORDER BY created_at")) {
            while (rs.next()) {
                seqs.add(rs.getLong(1));
            }
        }
        return seqs;
    }
}
