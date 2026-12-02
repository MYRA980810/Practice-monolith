package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadUserCardsPort.UserCard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FollowUserCardsAdapterTest {

    @Mock LoadUserPort loadUserPort;

    @InjectMocks FollowUserCardsAdapter adapter;

    @Test
    void loadCards_usesTheSharedDisplayNameRule_andTheAvatar() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        seller.updateAlias("jane-doe");
        seller.updateAvatar("https://cdn/avatar.png");
        var buyer = User.create("b@test.com", "hash", "Bob", "Buyer", null, Role.BUYER);
        when(loadUserPort.loadByIds(any())).thenReturn(List.of(seller, buyer));

        var cards = adapter.loadCards(Set.of(seller.getId(), buyer.getId()));

        assertThat(cards).containsEntry(seller.getId(), new UserCard("jane-doe", "https://cdn/avatar.png"));
        assertThat(cards).containsEntry(buyer.getId(), new UserCard("Bob Buyer", null));
    }

    @Test
    void loadCards_deactivatedUsers_areOmitted() {
        var gone = User.create("g@test.com", "hash", "Gone", "User", null, Role.BUYER);
        gone.deactivate();
        when(loadUserPort.loadByIds(any())).thenReturn(List.of(gone));

        assertThat(adapter.loadCards(Set.of(gone.getId()))).isEmpty();
    }

    @Test
    void loadCards_withoutAnyName_hasNullDisplayName() {
        var nameless = User.create("n@test.com", "hash", " ", null, null, Role.BUYER);
        when(loadUserPort.loadByIds(any())).thenReturn(List.of(nameless));

        assertThat(adapter.loadCards(Set.of(nameless.getId())))
                .containsEntry(nameless.getId(), new UserCard(null, null));
    }

    @Test
    void loadCards_emptyInput_skipsTheQuery() {
        assertThat(adapter.loadCards(Set.of())).isEmpty();

        verifyNoInteractions(loadUserPort);
    }
}
