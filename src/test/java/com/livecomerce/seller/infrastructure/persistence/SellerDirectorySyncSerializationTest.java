package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort.SellerDirectoryIdentity;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.application.SellerDirectoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real PostgreSQL: two syncs for the same seller must not interleave their read and write. Without
 * the per-seller lock, a sync that read "no active live" before a new live started could commit
 * after the sync that read the new live, leaving the seller shown as not live (or the reverse).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SellerDirectoryPersistenceAdapter.class, SellerDirectoryService.class,
        SellerDirectorySyncSerializationTest.Sources.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SellerDirectorySyncSerializationTest {

    @TestConfiguration
    static class Sources {
        @Bean ScriptedActiveLive scriptedActiveLive() {
            return new ScriptedActiveLive();
        }

        @Bean ScriptedRating scriptedRating() {
            return new ScriptedRating();
        }

        @Bean ScriptedIdentity scriptedIdentity() {
            return new ScriptedIdentity();
        }
    }

    /** The auth module's user, replaced per test. */
    static class ScriptedIdentity implements LoadSellerDirectoryIdentityPort {
        volatile Function<UUID, Optional<SellerDirectoryIdentity>> reader = sellerId -> Optional.empty();

        @Override
        public Optional<SellerDirectoryIdentity> loadIdentity(UUID sellerId) {
            return reader.apply(sellerId);
        }

        @Override
        public java.util.List<UUID> listSellerIds(UUID afterId, int limit) {
            return java.util.List.of();
        }
    }

    /** The review module's aggregate, replaced per test. */
    static class ScriptedRating implements LoadSellerRatingPort {
        volatile Function<UUID, Optional<SellerRating>> reader = sellerId -> Optional.empty();

        @Override
        public Optional<SellerRating> loadRating(UUID sellerId) {
            return reader.apply(sellerId);
        }

        @Override
        public Map<Integer, Long> loadStarBreakdown(UUID sellerId) {
            return Map.of();
        }
    }

    /** The owner's source of truth, replaced per test. */
    static class ScriptedActiveLive implements LoadSellerActiveLivePort {
        volatile Function<UUID, Optional<UUID>> reader = sellerId -> Optional.empty();

        @Override
        public Optional<UUID> loadActiveLiveId(UUID sellerId) {
            return reader.apply(sellerId);
        }
    }

    @Autowired SellerDirectoryService service;
    @Autowired ScriptedActiveLive     activeLive;
    @Autowired ScriptedRating         rating;
    @Autowired ScriptedIdentity       identity;
    @Autowired JdbcTemplate           jdbc;

    private UUID seller;

    @AfterEach
    void cleanUp() {
        if (seller != null) {
            jdbc.update("DELETE FROM seller_directory WHERE seller_id = ?", seller);
            jdbc.update("DELETE FROM users WHERE id = ?", seller);
        }
    }

    @Test
    void syncLive_aStaleReadCannotOverwriteANewerOne() throws Exception {
        seller = seedSeller();
        var newLive = UUID.randomUUID();
        var source = new AtomicReference<UUID>(null);          // live ended: no active live
        var reads = new AtomicInteger();
        var firstRead = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        activeLive.reader = sellerId -> {
            var value = Optional.ofNullable(source.get());
            if (reads.incrementAndGet() == 1) {
                firstRead.countDown();
                await(releaseFirst);                             // stale sync stalls before writing
            }
            return value;
        };

        var stale = CompletableFuture.runAsync(() -> service.syncLive(seller));
        assertThat(firstRead.await(10, TimeUnit.SECONDS)).isTrue();

        source.set(newLive);                                     // a new live starts
        var fresh = CompletableFuture.runAsync(() -> service.syncLive(seller));

        // The fresh sync must wait for the stale one instead of reading and writing first.
        assertThatThrownBy(() -> fresh.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        assertThat(reads.get()).isEqualTo(1);

        releaseFirst.countDown();
        stale.get(10, TimeUnit.SECONDS);
        fresh.get(10, TimeUnit.SECONDS);

        assertThat(reads.get()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT live_id FROM seller_directory WHERE seller_id = ?",
                UUID.class, seller)).isEqualTo(newLive);
    }

    @Test
    void syncRating_aStaleReadCannotOverwriteANewerOne() throws Exception {
        seller = seedSeller();
        var source = new AtomicReference<SellerRating>(null);   // no reviews yet
        var reads = new AtomicInteger();
        var firstRead = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        rating.reader = sellerId -> {
            var value = Optional.ofNullable(source.get());
            if (reads.incrementAndGet() == 1) {
                firstRead.countDown();
                await(releaseFirst);                             // stale sync stalls before writing
            }
            return value;
        };

        var stale = CompletableFuture.runAsync(() -> service.syncRating(seller));
        assertThat(firstRead.await(10, TimeUnit.SECONDS)).isTrue();

        source.set(new SellerRating(4.5, 1));                    // the first review is submitted
        var fresh = CompletableFuture.runAsync(() -> service.syncRating(seller));

        // The fresh sync must wait for the stale one instead of reading and writing first.
        assertThatThrownBy(() -> fresh.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        assertThat(reads.get()).isEqualTo(1);

        releaseFirst.countDown();
        stale.get(10, TimeUnit.SECONDS);
        fresh.get(10, TimeUnit.SECONDS);

        assertThat(reads.get()).isEqualTo(2);
        var row = jdbc.queryForMap(
                "SELECT average_rating, review_count FROM seller_directory WHERE seller_id = ?", seller);
        assertThat(((Number) row.get("review_count")).longValue()).isEqualTo(1);
        assertThat((BigDecimal) row.get("average_rating")).isEqualByComparingTo("4.5");
    }

    @Test
    void syncIdentity_aStaleReadCannotOverwriteANewerOne() throws Exception {
        seller = seedSeller();
        var created = java.time.OffsetDateTime.parse("2026-11-01T08:00:00Z");
        var active = new SellerDirectoryIdentity("Ana", null, "Ana", "Ana", "B", true, created);
        var source = new AtomicReference<>(active);
        var reads = new AtomicInteger();
        var firstRead = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        identity.reader = sellerId -> {
            var value = Optional.of(source.get());
            if (reads.incrementAndGet() == 1) {
                firstRead.countDown();
                await(releaseFirst);                             // stale sync stalls before writing
            }
            return value;
        };

        var stale = CompletableFuture.runAsync(() -> service.syncIdentity(seller));
        assertThat(firstRead.await(10, TimeUnit.SECONDS)).isTrue();

        // the seller is deactivated
        source.set(new SellerDirectoryIdentity("Ana", null, "Ana", "Ana", "B", false, created));
        var fresh = CompletableFuture.runAsync(() -> service.syncIdentity(seller));

        // The fresh sync must wait for the stale one instead of reading and writing first.
        assertThatThrownBy(() -> fresh.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        assertThat(reads.get()).isEqualTo(1);

        releaseFirst.countDown();
        stale.get(10, TimeUnit.SECONDS);
        fresh.get(10, TimeUnit.SECONDS);

        assertThat(reads.get()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT eligible FROM seller_directory WHERE seller_id = ?",
                Boolean.class, seller)).isFalse();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("test latch timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private UUID seedSeller() {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'User')
                """, id, "directory-sync-" + id + "@test.com");
        return id;
    }
}
