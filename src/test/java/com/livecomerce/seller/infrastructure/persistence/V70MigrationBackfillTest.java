package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.domain.SellerSearchText;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the real V70 against PostgreSQL: Flyway migrates a fresh, throwaway schema to V69, the test
 * seeds users, reviews and lives, then Flyway applies V70 and the backfill is checked.
 * <p>
 * It creates and drops its own schema, so it only runs when pointed at a disposable database
 * explicitly ({@code -Dmigration-test.jdbc-url=... -Dmigration-test.username=... -Dmigration-test.password=...});
 * otherwise it is skipped and never touches the default datasource.
 */
class V70MigrationBackfillTest {

    private static final String V70 = "/db/migration/V70__create_seller_directory.sql";
    private static final String BACKFILL_BEGIN = "-- BEGIN reusable backfill";
    private static final String BACKFILL_END = "-- END reusable backfill";

    private final String url = System.getProperty("migration-test.jdbc-url");
    private final String user = System.getProperty("migration-test.username", "postgres");
    private final String password = System.getProperty("migration-test.password", "");
    private final String schema = "v70_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private final UUID rated = UUID.randomUUID();
    private final UUID inactive = UUID.randomUUID();
    private final UUID incomplete = UUID.randomUUID();
    private final UUID buyer = UUID.randomUUID();
    private final UUID quiet = UUID.randomUUID();
    private final UUID newerLive = UUID.randomUUID();

    @BeforeEach
    void requireDisposableDatabase() {
        assumeTrue(url != null && !url.isBlank(),
                "V70MigrationBackfillTest needs -Dmigration-test.jdbc-url pointing at a throwaway PostgreSQL");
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
    void backfill_listsSellersOnly_withEligibilityNamesRatingAndLatestActiveLive_andRepairsDrift() throws Exception {
        flyway("69").migrate();
        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            // Reviews and lives reference orders/stores/products that are irrelevant here.
            exec(c, "DO $$ DECLARE r record; BEGIN FOR r IN SELECT conrelid::regclass AS t, conname FROM pg_constraint "
                    + "WHERE contype = 'f' AND conrelid IN ('reviews'::regclass, 'lives'::regclass) "
                    + "AND conname NOT LIKE '%seller_id%' LOOP EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', r.t, r.conname); "
                    + "END LOOP; END $$");

            seedUser(c, rated, "SELLER", "MaríaStore", "María", "Núñez", true, true, "http://a/avatar.png");
            seedUser(c, inactive, "SELLER", null, "Ana", "Gómez", false, true, null);
            seedUser(c, incomplete, "SELLER", "  ", "  José ", "   ", true, false, null);
            seedUser(c, buyer, "BUYER", null, "Bea", "Buyer", true, true, null);
            seedUser(c, quiet, "SELLER", null, "Ñandú", "  Pérez   Çelik ", true, true, null);

            review(c, rated, "4.00");
            review(c, rated, "5.00");
            review(c, rated, "4.33");
            live(c, UUID.randomUUID(), rated, "LIVE", "2026-12-01T10:00:00Z");
            live(c, newerLive, rated, "RECONNECTING", "2026-12-02T10:00:00Z");
            live(c, UUID.randomUUID(), rated, "ENDED", "2026-12-03T10:00:00Z");
            live(c, UUID.randomUUID(), quiet, "ENDED", "2026-12-03T10:00:00Z");
            live(c, UUID.randomUUID(), quiet, "SCHEDULED", null);
        }

        flyway("70").migrate();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            assertThat(count(c, "SELECT COUNT(*) FROM seller_directory")).isEqualTo(4);
            assertThat(count(c, "SELECT COUNT(*) FROM seller_directory WHERE seller_id = '" + buyer + "'")).isZero();

            var ratedRow = row(c, rated);
            assertThat(ratedRow.displayName).isEqualTo("MaríaStore");
            assertThat(ratedRow.avatarUrl).isEqualTo("http://a/avatar.png");
            assertThat(ratedRow.eligible).isTrue();
            assertThat(ratedRow.liveId).isEqualTo(newerLive);
            assertThat(ratedRow.averageRating).isEqualByComparingTo(new BigDecimal("4.4433"));
            assertThat(ratedRow.reviewCount).isEqualTo(3);

            assertThat(row(c, inactive).eligible).isFalse();
            var incompleteRow = row(c, incomplete);
            assertThat(incompleteRow.eligible).isFalse();
            assertThat(incompleteRow.displayName).isEqualTo("José");

            var quietRow = row(c, quiet);
            assertThat(quietRow.liveId).isNull();
            assertThat(quietRow.averageRating).isNull();
            assertThat(quietRow.reviewCount).isZero();

            // The block rewrites every owner's column from the source tables, so re-running it repairs drift.
            exec(c, "UPDATE seller_directory SET live_id = NULL, review_count = 99, search_text = 'stale' "
                    + "WHERE seller_id = '" + rated + "'");
            exec(c, reusableBackfill());

            var repaired = row(c, rated);
            assertThat(repaired.liveId).isEqualTo(newerLive);
            assertThat(repaired.reviewCount).isEqualTo(3);
            assertThat(repaired.searchText).isEqualTo("mariastore maria nunez");
            assertThat(count(c, "SELECT COUNT(*) FROM seller_directory")).isEqualTo(4);
        }
    }

    @Test
    void backfillSearchText_matchesTheJavaNormalizerOnLatinNames() throws Exception {
        flyway("69").migrate();
        List<String[]> names = List.of(
                new String[] {"MaríaStore", "María José", "Núñez"},
                new String[] {null, "Ñandú", "  Pérez   Çelik "},
                new String[] {"ÁÉÍÓÚ", "Ü Ä Ö", "ÀÈÌÒÙ ÂÊÎÔÛ ÃÕ"},
                new String[] {"  ", "Plain", "Name"},
                new String[] {"lower", "UPPER", "MiXed\tTabs"});
        var ids = new ArrayList<UUID>();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            for (var n : names) {
                var id = UUID.randomUUID();
                ids.add(id);
                seedUser(c, id, "SELLER", n[0], n[1], n[2], true, true, null);
            }
        }

        flyway("70").migrate();

        try (Connection c = connect()) {
            exec(c, "SET search_path = " + schema);
            for (int i = 0; i < names.size(); i++) {
                var n = names.get(i);
                assertThat(row(c, ids.get(i)).searchText)
                        .as("search_text of %s", Arrays.toString(n))
                        .isEqualTo(SellerSearchText.of(n[0], n[1], n[2]));
            }
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private record Row(String displayName, String avatarUrl, String searchText, boolean eligible,
                       UUID liveId, BigDecimal averageRating, long reviewCount) {}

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

    private static long count(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement(); var rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static Row row(Connection c, UUID sellerId) throws SQLException {
        try (Statement st = c.createStatement();
             var rs = st.executeQuery("SELECT display_name, avatar_url, search_text, eligible, live_id, "
                     + "average_rating, review_count FROM seller_directory WHERE seller_id = '" + sellerId + "'")) {
            assertThat(rs.next()).as("directory row of %s", sellerId).isTrue();
            return new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                    rs.getObject(5, UUID.class), rs.getBigDecimal(6), rs.getLong(7));
        }
    }

    private static void seedUser(Connection c, UUID id, String role, String alias, String first, String last,
                                 boolean active, boolean profileComplete, String avatar) throws SQLException {
        try (var ps = c.prepareStatement("""
                INSERT INTO users (id, email, password_hash, role, alias, first_name, last_name,
                                   is_active, profile_complete, avatar_url)
                VALUES (?, ?, 'hash', ?, ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setObject(1, id);
            ps.setString(2, "v70-" + id + "@test.com");
            ps.setString(3, role);
            ps.setString(4, alias);
            ps.setString(5, first);
            ps.setString(6, last);
            ps.setBoolean(7, active);
            ps.setBoolean(8, profileComplete);
            ps.setString(9, avatar);
            ps.executeUpdate();
        }
    }

    private static void review(Connection c, UUID seller, String score) throws SQLException {
        try (var ps = c.prepareStatement("""
                INSERT INTO reviews (order_id, store_id, buyer_id, description_accuracy_rating,
                                     packaging_condition_rating, delivery_timeliness_rating,
                                     seller_attention_rating, ranking_impact_score, seller_id)
                VALUES (?, ?, ?, 4, 4, 4, 4, ?, ?)
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, UUID.randomUUID());
            ps.setObject(3, UUID.randomUUID());
            ps.setBigDecimal(4, new BigDecimal(score));
            ps.setObject(5, seller);
            ps.executeUpdate();
        }
    }

    private static void live(Connection c, UUID id, UUID seller, String status, String startedAt) throws SQLException {
        try (var ps = c.prepareStatement("""
                INSERT INTO lives (id, seller_id, title, status, started_at)
                VALUES (?, ?, 'Live', ?, ?::timestamptz)
                """)) {
            ps.setObject(1, id);
            ps.setObject(2, seller);
            ps.setString(3, status);
            ps.setString(4, startedAt);
            ps.executeUpdate();
        }
    }

    private static String reusableBackfill() throws IOException {
        try (InputStream in = V70MigrationBackfillTest.class.getResourceAsStream(V70)) {
            assertThat(in).as(V70 + " on the classpath").isNotNull();
            var sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            int begin = sql.indexOf(BACKFILL_BEGIN);
            int end = sql.indexOf(BACKFILL_END);
            assertThat(begin).as("V70 marks its reusable backfill block").isNotNegative();
            assertThat(end).isGreaterThan(begin);
            return sql.substring(sql.indexOf('\n', begin) + 1, end);
        }
    }
}
