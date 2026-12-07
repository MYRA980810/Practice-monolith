package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.application.port.out.SellerDirectoryPort.Identity;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.SyncScope;
import com.livecomerce.seller.application.query.SellerDirectoryEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real (Flyway-migrated) PostgreSQL schema. Each adapter call commits on its own,
 * so the test runs without a wrapping transaction and cleans up after itself. The directory table is
 * shared with real data, so every assertion filters on the ids seeded here through a unique marker
 * in the search text.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SellerDirectoryPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SellerDirectoryPersistenceAdapterTest {

    @Autowired SellerDirectoryPersistenceAdapter adapter;
    @Autowired JdbcTemplate                      jdbc;
    @Autowired PlatformTransactionManager        txManager;

    private final List<UUID> users = new ArrayList<>();
    private final String marker = "zq" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);

    @AfterEach
    void cleanUp() {
        for (UUID id : users) {
            jdbc.update("DELETE FROM seller_directory WHERE seller_id = ?", id);
        }
        for (UUID id : users) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    void partialUpserts_doNotClobberTheOtherOwnersColumns() {
        var seller = seedUser();
        var liveId = UUID.randomUUID();
        var createdAt = OffsetDateTime.parse("2026-11-01T08:00:00Z");

        adapter.upsertRating(seller, new BigDecimal("4.5000"), 3);
        adapter.upsertLive(seller, liveId);
        adapter.upsertIdentity(identity(seller, "Ana", marker + " ana", true, createdAt));

        var entry = onlyEntry();
        assertThat(entry.displayName()).isEqualTo("Ana");
        assertThat(entry.liveId()).isEqualTo(liveId);
        assertThat(entry.averageRating()).isEqualByComparingTo("4.5");
        assertThat(entry.reviewCount()).isEqualTo(3);
        assertThat(entry.createdAt().toInstant()).isEqualTo(createdAt.toInstant());

        adapter.upsertIdentity(identity(seller, "Ana B", marker + " ana b", true, createdAt));
        adapter.upsertLive(seller, null);
        adapter.upsertRating(seller, null, 0);

        entry = onlyEntry();
        assertThat(entry.displayName()).isEqualTo("Ana B");
        assertThat(entry.liveId()).isNull();
        assertThat(entry.averageRating()).isNull();
        assertThat(entry.reviewCount()).isZero();
    }

    @Test
    void upserts_reportWhetherTheyChangedTheRow_soReconciliationCanMeasureDrift() {
        var seller = seedUser();
        var liveId = UUID.randomUUID();
        var createdAt = OffsetDateTime.parse("2026-11-01T08:00:00Z");

        assertThat(adapter.upsertIdentity(identity(seller, "Ana", marker, true, createdAt))).isTrue();
        assertThat(adapter.upsertIdentity(identity(seller, "Ana", marker, true, createdAt))).isFalse();
        assertThat(adapter.upsertIdentity(identity(seller, "Ana", marker, false, createdAt))).isTrue();

        assertThat(adapter.upsertLive(seller, liveId)).isTrue();
        assertThat(adapter.upsertLive(seller, liveId)).isFalse();
        assertThat(adapter.upsertLive(seller, null)).isTrue();
        assertThat(adapter.upsertLive(seller, null)).isFalse();

        // 4.5 and 4.5000 are the same NUMERIC value: no drift.
        assertThat(adapter.upsertRating(seller, new BigDecimal("4.5"), 3)).isTrue();
        assertThat(adapter.upsertRating(seller, new BigDecimal("4.5000"), 3)).isFalse();
        assertThat(adapter.upsertRating(seller, null, 0)).isTrue();
        assertThat(adapter.upsertRating(seller, null, 0)).isFalse();
    }

    @Test
    void markIneligible_hidesAnExistingRow_andNeverCreatesOne() {
        var listed = seedUser();
        var absent = seedUser();
        adapter.upsertIdentity(identity(listed, "Ana", marker, true, OffsetDateTime.now()));

        assertThat(adapter.markIneligible(listed)).isTrue();
        assertThat(adapter.markIneligible(listed)).isFalse();
        assertThat(adapter.markIneligible(absent)).isFalse();

        assertThat(search(marker, 0, 10)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM seller_directory WHERE seller_id = ?",
                Integer.class, absent)).isZero();
    }

    @Test
    void search_returnsOnlyEligibleSellers() {
        var eligible = seedUser();
        var hidden = seedUser();
        adapter.upsertIdentity(identity(eligible, "Visible", marker + " visible", true, OffsetDateTime.now()));
        adapter.upsertIdentity(identity(hidden, "Hidden", marker + " hidden", false, OffsetDateTime.now()));
        var liveOnly = seedUser();
        adapter.upsertLive(liveOnly, UUID.randomUUID());

        assertThat(search(marker, 0, 10)).extracting(SellerDirectoryEntry::sellerId).containsExactly(eligible);
    }

    @Test
    void search_ordersLiveFirst_thenRatingDesc_unratedLast_thenCount_createdAt_id_andIsStableAcrossPages() {
        var live = seedUser();
        var top = seedUser();
        var lessReviews = seedUser();
        var manyReviews = seedUser();
        var older = seedUser();
        var unrated = seedUser();
        var tieA = seedUser();
        var tieB = seedUser();
        var base = OffsetDateTime.parse("2026-11-01T00:00:00Z");

        add(live, base, null, 0, UUID.randomUUID());                    // live beats any rating
        add(top, base, "4.9", 2, null);
        add(manyReviews, base, "4.5", 30, null);
        add(lessReviews, base, "4.5", 3, null);
        add(older, base.minusDays(5), "4.0", 3, null);
        add(unrated, base.plusDays(9), null, 0, null);                  // unrated goes after rated
        add(tieA, base.plusDays(1), "3.0", 1, null);                    // newest created_at first
        add(tieB, base.plusDays(1), "3.0", 1, null);                    // same everything: id desc breaks it

        // seller_id DESC compares uuids as unsigned bytes: the canonical text sorts the same way.
        var idDesc = Comparator.comparing(UUID::toString).reversed();
        var expected = new ArrayList<>(List.of(live, top, manyReviews, lessReviews, older));
        expected.addAll(List.of(tieA, tieB).stream().sorted(idDesc).toList());
        expected.add(unrated);

        var paged = new ArrayList<UUID>();
        for (int page = 0; page < 4; page++) {
            // client sort must be ignored
            var result = adapter.search(marker, PageRequest.of(page, 2, Sort.by("displayName")));
            assertThat(result.getTotalElements()).isEqualTo(8);
            result.forEach(e -> paged.add(e.sellerId()));
        }

        assertThat(paged).containsExactlyElementsOf(expected);
    }

    @Test
    void search_matchesTheNormalizedTerm_andEscapesLikeWildcards() {
        var plain = seedUser();
        var percent = seedUser();
        var underscore = seedUser();
        var backslash = seedUser();
        adapter.upsertIdentity(identity(plain, "Plain", marker + " abcd", true, OffsetDateTime.now()));
        adapter.upsertIdentity(identity(percent, "Percent", marker + " 100%off", true, OffsetDateTime.now()));
        adapter.upsertIdentity(identity(underscore, "Under", marker + " a_c", true, OffsetDateTime.now()));
        adapter.upsertIdentity(identity(backslash, "Back", marker + " x\\y", true, OffsetDateTime.now()));

        assertThat(ids(search(marker + " a", 0, 10))).containsExactlyInAnyOrder(plain, underscore);
        assertThat(ids(search("%off", 0, 10))).containsExactly(percent);
        assertThat(ids(search("a_c", 0, 10))).containsExactly(underscore);   // _ is not "any char"
        assertThat(ids(search("x\\y", 0, 10))).containsExactly(backslash);
        assertThat(ids(search("%", 0, 10))).containsExactly(percent);        // % is not "match all"
        assertThat(ids(search(marker, 0, 10))).hasSize(4);
    }

    @Test
    void search_withoutAQuery_listsEveryEligibleSeller() {
        var seller = seedUser();
        adapter.upsertIdentity(identity(seller, "Any", marker, true, OffsetDateTime.now()));

        assertThat(adapter.search(null, PageRequest.of(0, 1000)).getContent())
                .extracting(SellerDirectoryEntry::sellerId).contains(seller);
        assertThat(adapter.search("", PageRequest.of(0, 1000)).getContent())
                .extracting(SellerDirectoryEntry::sellerId).contains(seller);
    }

    @Test
    void lockForSync_holdsTheSellersScopeLockUntilTheTransactionEnds() {
        var seller = UUID.randomUUID();

        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            adapter.lockForSync(seller, SyncScope.LIVE);

            assertThat(canLockElsewhere(seller, SyncScope.LIVE)).isFalse();
            assertThat(canLockElsewhere(seller, SyncScope.RATING)).isTrue();
            assertThat(canLockElsewhere(seller, SyncScope.IDENTITY)).isTrue();
            assertThat(canLockElsewhere(UUID.randomUUID(), SyncScope.LIVE)).isTrue();
        });

        assertThat(canLockElsewhere(seller, SyncScope.LIVE)).isTrue();
    }

    @Test
    void lockForSync_outsideATransaction_isRejected() {
        // A session-less xact lock would be released at once and serialize nothing.
        assertThatThrownBy(() -> adapter.lockForSync(UUID.randomUUID(), SyncScope.LIVE))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void add(UUID seller, OffsetDateTime createdAt, String rating, long count, UUID liveId) {
        adapter.upsertIdentity(identity(seller, "S", marker, true, createdAt));
        adapter.upsertRating(seller, rating == null ? null : new BigDecimal(rating), count);
        adapter.upsertLive(seller, liveId);
    }

    private static Identity identity(UUID seller, String name, String searchText, boolean eligible,
                                     OffsetDateTime createdAt) {
        return new Identity(seller, name, null, searchText, eligible, createdAt);
    }

    private List<SellerDirectoryEntry> search(String q, int page, int size) {
        return adapter.search(q, PageRequest.of(page, size)).getContent().stream()
                .filter(e -> users.contains(e.sellerId()))
                .toList();
    }

    private static List<UUID> ids(List<SellerDirectoryEntry> entries) {
        return entries.stream().map(SellerDirectoryEntry::sellerId).toList();
    }

    private SellerDirectoryEntry onlyEntry() {
        // Visibility by id: an ineligible row would be hidden by search, so read the sole seller back.
        var seller = users.getFirst();
        var page = adapter.search(null, PageRequest.of(0, 10_000)).getContent();
        return page.stream().filter(e -> e.sellerId().equals(seller)).findFirst().orElseThrow();
    }

    /** Tries the lock from another connection, giving up after a short lock timeout. */
    private boolean canLockElsewhere(UUID seller, SyncScope scope) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                new TransactionTemplate(txManager).executeWithoutResult(status -> {
                    jdbc.execute("SET LOCAL lock_timeout = '200ms'");
                    adapter.lockForSync(seller, scope);
                });
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }).join();
    }

    private UUID seedUser() {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'User')
                """, id, "directory-" + id + "@test.com");
        users.add(id);
        return id;
    }
}
