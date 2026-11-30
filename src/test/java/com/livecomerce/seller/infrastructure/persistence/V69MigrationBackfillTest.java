package com.livecomerce.seller.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the real V69 against PostgreSQL: Flyway migrates a fresh, throwaway schema to V68, the test
 * seeds store_followers, then Flyway applies V69 and the backfill is checked.
 * <p>
 * It creates and drops its own schema, so it only runs when pointed at a disposable database
 * explicitly ({@code -Dmigration-test.jdbc-url=... -Dmigration-test.username=... -Dmigration-test.password=...});
 * otherwise it is skipped and never touches the default datasource.
 */
class V69MigrationBackfillTest {

    private static final String V69 = "/db/migration/V69__create_seller_follows.sql";
    private static final String BACKFILL_BEGIN = "-- BEGIN reusable backfill";
    private static final String BACKFILL_END = "-- END reusable backfill";

    private final String url = System.getProperty("migration-test.jdbc-url");
    private final String user = System.getProperty("migration-test.username", "postgres");
    private final String password = System.getProperty("migration-test.password", "");
    private final String schema = "v69_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private final UUID ownerA = UUID.randomUUID();
    private final UUID ownerB = UUID.randomUUID();
    private final UUID buyer1 = UUID.randomUUID();
    private final UUID buyer2 = UUID.randomUUID();

    @BeforeEach
    void requireDisposableDatabase() {
        assumeTrue(url != null && !url.isBlank(),
                "V69MigrationBackfillTest needs -Dmigration-test.jdbc-url pointing at a throwaway PostgreSQL");
    }

    @AfterEach
    void dropSchema() throws SQLException {
        if (url == null || url.isBlank()) {
            return;
        }
        try (Connection c = connect(); Statement st = c.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    void backfill_followsTheStoreOwner_keepingTheEarliestFollow_skippingSelfFollows_andIsIdempotent() throws Exception {
        flyway("68").migrate();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            // stores.user_id is UNIQUE today, so one (follower, owner) pair maps to a single store row.
            // Drop it in this throwaway schema to prove the backfill also collapses several store
            // follows to the same owner into one seller follow (older data / future multi-store).
            exec(c, "ALTER TABLE stores DROP CONSTRAINT stores_user_id_key");

            seedUser(c, ownerA, "SELLER");
            seedUser(c, ownerB, "SELLER");
            seedUser(c, buyer1, "BUYER");
            seedUser(c, buyer2, "BUYER");
            var storeA1 = seedStore(c, ownerA);
            var storeA2 = seedStore(c, ownerA);
            var storeB  = seedStore(c, ownerB);

            follow(c, storeA1, buyer1, "2026-03-01T00:00:00Z");
            follow(c, storeA2, buyer1, "2026-01-01T00:00:00Z"); // same owner, earlier: wins
            follow(c, storeA1, buyer2, "2026-02-01T00:00:00Z");
            follow(c, storeA1, ownerA, "2026-04-01T00:00:00Z"); // owner follows own store: skipped
            follow(c, storeB, buyer1, "2026-05-01T00:00:00Z");
            follow(c, storeB, ownerA, "2026-06-01T00:00:00Z");  // a seller following another seller's store: kept
        }

        flyway("69").migrate();

        var expected = List.of(
                row(buyer1, ownerA, "2026-01-01T00:00:00Z"),
                row(buyer2, ownerA, "2026-02-01T00:00:00Z"),
                row(buyer1, ownerB, "2026-05-01T00:00:00Z"),
                row(ownerA, ownerB, "2026-06-01T00:00:00Z"));

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            assertThat(sellerFollows(c)).containsExactlyInAnyOrderElementsOf(expected);

            // The cleanup migration that drops store_followers re-runs this exact block first.
            exec(c, reusableBackfill());

            assertThat(sellerFollows(c)).containsExactlyInAnyOrderElementsOf(expected);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private record Row(UUID followerId, UUID sellerId, OffsetDateTime createdAt) {}

    private static Row row(UUID follower, UUID seller, String at) {
        return new Row(follower, seller, OffsetDateTime.parse(at));
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(url, user, password)
                .schemas(schema)
                .createSchemas(true)
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static void seedUser(Connection c, UUID id, String role) throws SQLException {
        try (var ps = c.prepareStatement("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """)) {
            ps.setObject(1, id);
            ps.setString(2, "v69-" + id + "@test.com");
            ps.setString(3, role);
            ps.executeUpdate();
        }
    }

    private static UUID seedStore(Connection c, UUID owner) throws SQLException {
        var id = UUID.randomUUID();
        try (var ps = c.prepareStatement("INSERT INTO stores (id, user_id, name, slug) VALUES (?, ?, 'Store', ?)")) {
            ps.setObject(1, id);
            ps.setObject(2, owner);
            ps.setString(3, "store-" + id);
            ps.executeUpdate();
        }
        return id;
    }

    private static void follow(Connection c, UUID store, UUID user, String at) throws SQLException {
        try (var ps = c.prepareStatement("INSERT INTO store_followers (store_id, user_id, created_at) VALUES (?, ?, ?)")) {
            ps.setObject(1, store);
            ps.setObject(2, user);
            ps.setObject(3, OffsetDateTime.parse(at));
            ps.executeUpdate();
        }
    }

    private static List<Row> sellerFollows(Connection c) throws SQLException {
        List<Row> rows = new ArrayList<>();
        try (Statement st = c.createStatement();
             var rs = st.executeQuery("SELECT follower_id, seller_id, created_at FROM seller_follows")) {
            while (rs.next()) {
                rows.add(new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, OffsetDateTime.class).withOffsetSameInstant(java.time.ZoneOffset.UTC)));
            }
        }
        return rows;
    }

    private static String reusableBackfill() throws IOException {
        try (InputStream in = V69MigrationBackfillTest.class.getResourceAsStream(V69)) {
            assertThat(in).as(V69 + " on the classpath").isNotNull();
            var sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            int begin = sql.indexOf(BACKFILL_BEGIN);
            int end = sql.indexOf(BACKFILL_END);
            assertThat(begin).as("V69 marks its reusable backfill block").isNotNegative();
            assertThat(end).isGreaterThan(begin);
            return sql.substring(sql.indexOf('\n', begin) + 1, end);
        }
    }
}
