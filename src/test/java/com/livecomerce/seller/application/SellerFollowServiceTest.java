package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerIdentityPort;
import com.livecomerce.seller.LoadSellerIdentityPort.SellerIdentity;
import com.livecomerce.seller.LoadUserCardsPort;
import com.livecomerce.seller.LoadUserCardsPort.UserCard;
import com.livecomerce.seller.application.port.out.SellerFollowPort;
import com.livecomerce.seller.application.port.out.SellerFollowPort.FollowRow;
import com.livecomerce.seller.domain.CannotFollowSelfException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerFollowServiceTest {

    @Mock SellerFollowPort       followPort;
    @Mock LoadSellerIdentityPort identityPort;
    @Mock LoadUserCardsPort      userCardsPort;

    @InjectMocks SellerFollowService service;

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID BUYER_ID  = UUID.randomUUID();

    // ── follow ──────────────────────────────────────────────────────────────

    @Test
    void follow_activeSeller_insertsIfAbsent() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.of(new SellerIdentity("Jane", null)));

        service.follow(BUYER_ID, SELLER_ID);

        verify(followPort).followIfAbsent(BUYER_ID, SELLER_ID);
    }

    @Test
    void follow_unknownOrDeactivatedSeller_throwsSellerNotFound_andWritesNothing() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.follow(BUYER_ID, SELLER_ID))
                .isInstanceOf(SellerNotFoundException.class);

        verify(followPort, never()).followIfAbsent(any(), any());
    }

    @Test
    void follow_self_throwsCannotFollowSelf_beforeAnyLookup() {
        assertThatThrownBy(() -> service.follow(SELLER_ID, SELLER_ID))
                .isInstanceOf(CannotFollowSelfException.class)
                .satisfies(e -> assertThat(((CannotFollowSelfException) e).getCode()).isEqualTo("CANNOT_FOLLOW_SELF"));

        verifyNoInteractions(identityPort, followPort);
    }

    // ── tryFollow (deprecated store endpoint: never fails on the seller) ────

    @Test
    void tryFollow_activeSeller_followsAndReportsTrue() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.of(new SellerIdentity("Jane", null)));

        assertThat(service.tryFollow(BUYER_ID, SELLER_ID)).isTrue();

        verify(followPort).followIfAbsent(BUYER_ID, SELLER_ID);
    }

    @Test
    void tryFollow_ownerNotAnActiveSeller_isNoOp_returningFalse() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.empty());

        assertThat(service.tryFollow(BUYER_ID, SELLER_ID)).isFalse();

        verify(followPort, never()).followIfAbsent(any(), any());
    }

    @Test
    void tryFollow_self_isNoOp_returningFalse() {
        assertThat(service.tryFollow(SELLER_ID, SELLER_ID)).isFalse();

        verifyNoInteractions(identityPort, followPort);
    }

    // ── unfollow ────────────────────────────────────────────────────────────

    @Test
    void unfollow_deletesWithoutCheckingTheSeller() {
        service.unfollow(BUYER_ID, SELLER_ID);

        verify(followPort).unfollow(BUYER_ID, SELLER_ID);
        verifyNoInteractions(identityPort);
    }

    // ── counts / status ─────────────────────────────────────────────────────

    @Test
    void countFollowers_delegatesToPort() {
        when(followPort.countFollowers(SELLER_ID)).thenReturn(7L);

        assertThat(service.countFollowers(SELLER_ID)).isEqualTo(7L);
    }

    @Test
    void countFollowersBatch_emptyInput_isEmptyWithoutQuery() {
        assertThat(service.countFollowers(Set.of())).isEmpty();

        verifyNoInteractions(followPort);
    }

    @Test
    void countFollowersBatch_delegatesToPort() {
        when(followPort.countFollowers(Set.of(SELLER_ID))).thenReturn(Map.of(SELLER_ID, 3L));

        assertThat(service.countFollowers(Set.of(SELLER_ID))).containsEntry(SELLER_ID, 3L);
    }

    @Test
    void isFollowing_delegatesToPort() {
        when(followPort.isFollowing(BUYER_ID, SELLER_ID)).thenReturn(true);

        assertThat(service.isFollowing(BUYER_ID, SELLER_ID)).isTrue();
    }

    @Test
    void loadFollowerIds_delegatesToPort() {
        when(followPort.loadFollowerIds(SELLER_ID)).thenReturn(List.of(BUYER_ID));

        assertThat(service.loadFollowerIds(SELLER_ID)).containsExactly(BUYER_ID);
    }

    // ── lists ───────────────────────────────────────────────────────────────

    @Test
    void listFollowers_activeSeller_returnsPageWithCards_andNullFieldsForMissingCards() {
        var other = UUID.randomUUID();
        var at = OffsetDateTime.parse("2026-11-28T10:00:00Z");
        var pageable = PageRequest.of(0, 20);
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.of(new SellerIdentity("Jane", null)));
        when(followPort.findFollowers(SELLER_ID, pageable)).thenReturn(new PageImpl<>(
                List.of(new FollowRow(BUYER_ID, at), new FollowRow(other, at)), pageable, 2));
        when(userCardsPort.loadCards(any())).thenReturn(Map.of(BUYER_ID, new UserCard("Bob", "https://a/b.png")));

        var page = service.listFollowers(SELLER_ID, pageable);

        assertThat(page.getTotalElements()).isEqualTo(2);
        var first = page.getContent().getFirst();
        assertThat(first.userId()).isEqualTo(BUYER_ID);
        assertThat(first.displayName()).isEqualTo("Bob");
        assertThat(first.avatarUrl()).isEqualTo("https://a/b.png");
        assertThat(first.followedAt()).isEqualTo(at);
        var second = page.getContent().get(1);
        assertThat(second.userId()).isEqualTo(other);
        assertThat(second.displayName()).isNull();
        assertThat(second.avatarUrl()).isNull();
    }

    @Test
    void listFollowers_unknownSeller_throwsSellerNotFound() {
        when(identityPort.loadSeller(SELLER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listFollowers(SELLER_ID, PageRequest.of(0, 20)))
                .isInstanceOf(SellerNotFoundException.class);
    }

    @Test
    void listFollowedSellers_returnsPageWithSellerCards() {
        var at = OffsetDateTime.parse("2026-11-28T10:00:00Z");
        var pageable = PageRequest.of(0, 20);
        when(followPort.findFollowed(BUYER_ID, pageable)).thenReturn(new PageImpl<>(
                List.of(new FollowRow(SELLER_ID, at)), pageable, 1));
        when(userCardsPort.loadCards(any())).thenReturn(Map.of(SELLER_ID, new UserCard("Jane", null)));

        var page = service.listFollowedSellers(BUYER_ID, pageable);

        assertThat(page.getContent()).singleElement().satisfies(s -> {
            assertThat(s.sellerId()).isEqualTo(SELLER_ID);
            assertThat(s.displayName()).isEqualTo("Jane");
            assertThat(s.followedAt()).isEqualTo(at);
        });
    }

    @Test
    void listFollowedSellers_emptyPage_doesNotLoadCards() {
        var pageable = PageRequest.of(0, 20);
        when(followPort.findFollowed(BUYER_ID, pageable)).thenReturn(new PageImpl<>(List.of(), pageable, 0));

        assertThat(service.listFollowedSellers(BUYER_ID, pageable).getContent()).isEmpty();

        verifyNoInteractions(userCardsPort);
    }
}
