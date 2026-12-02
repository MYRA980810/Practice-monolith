package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.application.port.out.SellerFollowPort.FollowRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real (Flyway-migrated) PostgreSQL schema: the primary key is what makes
 * {@code followIfAbsent} idempotent (ON CONFLICT DO NOTHING). Each adapter call commits on its own,
 * so the test runs without a wrapping transaction and cleans up after itself.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SellerFollowPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SellerFollowPersistenceAdapterTest {

    @Autowired SellerFollowPersistenceAdapter adapter;
    @Autowired JdbcTemplate                   jdbc;

    private final List<UUID> users = new ArrayList<>();
    private UUID seller;
    private UUID otherSeller;
    private UUID buyer;
    private UUID otherBuyer;

    @BeforeEach
    void seed() {
        seller      = seedUser("SELLER");
        otherSeller = seedUser("SELLER");
        buyer       = seedUser("BUYER");
        otherBuyer  = seedUser("BUYER");
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : users) {
            jdbc.update("DELETE FROM seller_follows WHERE follower_id = ? OR seller_id = ?", id, id);
        }
        for (UUID id : users) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    void followIfAbsent_firstFollow_isStored_andReportsInserted() {
        assertThat(adapter.followIfAbsent(buyer, seller)).isTrue();

        assertThat(adapter.isFollowing(buyer, seller)).isTrue();
        assertThat(adapter.countFollowers(seller)).isEqualTo(1);
    }

    @Test
    void followIfAbsent_duplicate_isNoOp_andKeepsTheOriginalRow() {
        var originalAt = OffsetDateTime.parse("2026-11-01T08:00:00Z");
        insertFollow(buyer, seller, originalAt);

        assertThat(adapter.followIfAbsent(buyer, seller)).isFalse();

        assertThat(adapter.countFollowers(seller)).isEqualTo(1);
        var page = adapter.findFollowers(seller, PageRequest.of(0, 10));
        assertThat(page.getContent().getFirst().followedAt().toInstant()).isEqualTo(originalAt.toInstant());
    }

    @Test
    void selfFollow_isRejectedByTheDatabase() {
        assertThatThrownBy(() -> insertFollow(seller, seller, OffsetDateTime.now()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unfollow_removesOnlyThatPair_andIsIdempotent() {
        adapter.followIfAbsent(buyer, seller);
        adapter.followIfAbsent(buyer, otherSeller);

        adapter.unfollow(buyer, seller);
        adapter.unfollow(buyer, seller);

        assertThat(adapter.isFollowing(buyer, seller)).isFalse();
        assertThat(adapter.isFollowing(buyer, otherSeller)).isTrue();
    }

    @Test
    void countFollowersBatch_returnsOnlySellersWithFollowers() {
        adapter.followIfAbsent(buyer, seller);
        adapter.followIfAbsent(otherBuyer, seller);

        var counts = adapter.countFollowers(Set.of(seller, otherSeller));

        assertThat(counts).containsEntry(seller, 2L).doesNotContainKey(otherSeller);
    }

    @Test
    void loadFollowerIds_returnsEveryFollowerOfTheSeller() {
        adapter.followIfAbsent(buyer, seller);
        adapter.followIfAbsent(otherBuyer, seller);
        adapter.followIfAbsent(buyer, otherSeller);

        assertThat(adapter.loadFollowerIds(seller)).containsExactlyInAnyOrder(buyer, otherBuyer);
    }

    @Test
    void findFollowers_isNewestFirst_paginated_andIgnoresClientSort() {
        insertFollow(buyer, seller, OffsetDateTime.parse("2026-11-20T10:00:00Z"));
        insertFollow(otherBuyer, seller, OffsetDateTime.parse("2026-11-22T10:00:00Z"));
        insertFollow(buyer, otherSeller, OffsetDateTime.parse("2026-11-23T10:00:00Z"));

        var first = adapter.findFollowers(seller, PageRequest.of(0, 1, Sort.by("createdAt").ascending()));
        var second = adapter.findFollowers(seller, PageRequest.of(1, 1));

        assertThat(first.getTotalElements()).isEqualTo(2);
        assertThat(first.getContent()).extracting(FollowRow::userId).containsExactly(otherBuyer);
        assertThat(second.getContent()).extracting(FollowRow::userId).containsExactly(buyer);
    }

    @Test
    void findFollowed_listsTheSellersTheBuyerFollows_newestFirst() {
        insertFollow(buyer, seller, OffsetDateTime.parse("2026-11-20T10:00:00Z"));
        insertFollow(buyer, otherSeller, OffsetDateTime.parse("2026-11-22T10:00:00Z"));
        insertFollow(otherBuyer, seller, OffsetDateTime.parse("2026-11-23T10:00:00Z"));

        var page = adapter.findFollowed(buyer, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(FollowRow::userId).containsExactly(otherSeller, seller);
    }

    private void insertFollow(UUID follower, UUID followed, OffsetDateTime at) {
        jdbc.update("INSERT INTO seller_follows (follower_id, seller_id, created_at) VALUES (?, ?, ?)",
                follower, followed, at);
    }

    private UUID seedUser(String role) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, id, "follow-" + id + "@test.com", role);
        users.add(id);
        return id;
    }
}
