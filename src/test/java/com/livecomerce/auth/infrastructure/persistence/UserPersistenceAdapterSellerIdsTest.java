package com.livecomerce.auth.infrastructure.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real schema; the users table may hold other rows, so the walk covers the whole table and only
 * the ids seeded here are asserted.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(UserPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UserPersistenceAdapterSellerIdsTest {

    @Autowired UserPersistenceAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> seeded = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        seeded.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void loadSellerIdsAfter_walksEverySellerInIdOrder_inPages_skippingOtherRoles() {
        var sellers = List.of(seed("SELLER"), seed("SELLER"), seed("SELLER"));
        var buyer = seed("BUYER");
        var noRole = seed(null);

        var walked = new ArrayList<UUID>();
        var cursor = new UUID(0L, 0L);
        List<UUID> page;
        do {
            page = adapter.loadSellerIdsAfter(cursor, 2);
            assertThat(page.size()).isLessThanOrEqualTo(2);
            walked.addAll(page);
            if (!page.isEmpty()) {
                cursor = page.getLast();
            }
        } while (page.size() == 2);

        // ORDER BY id on a uuid column compares unsigned bytes: the canonical text sorts the same way.
        assertThat(walked.stream().filter(seeded::contains).toList()).containsExactlyElementsOf(
                sellers.stream().sorted(Comparator.comparing(UUID::toString)).toList());
        assertThat(walked).doesNotContain(buyer, noRole).doesNotHaveDuplicates();
    }

    private UUID seed(String role) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, id, "ids-" + id + "@test.com", role);
        seeded.add(id);
        return id;
    }
}
