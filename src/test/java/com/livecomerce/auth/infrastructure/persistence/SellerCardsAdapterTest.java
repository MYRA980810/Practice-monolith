package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.live.LoadSellerCardsPort.SellerCard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerCardsAdapterTest {

    @Mock LoadUserPort loadUserPort;

    @InjectMocks SellerCardsAdapter adapter;

    @Test
    void loadCards_nameAndAvatarOfEverySeller_fromOneUserLoad() {
        var jane = user("jane@test.com", "Jane", "Doe", "https://cdn/jane.png");
        jane.updateAlias("jane-doe");
        var john = user("john@test.com", "John", "Roe", "https://cdn/john.png");
        when(loadUserPort.loadByIds(Set.of(jane.getId(), john.getId()))).thenReturn(List.of(jane, john));

        var result = adapter.loadCards(Set.of(jane.getId(), john.getId()));

        assertThat(result)
                .containsEntry(jane.getId(), new SellerCard("jane-doe", "https://cdn/jane.png"))
                .containsEntry(john.getId(), new SellerCard("John Roe", "https://cdn/john.png"));
        verify(loadUserPort, times(1)).loadByIds(any());
    }

    @Test
    void loadCards_nameFollowsTheSellerNamesRule() {
        var user = user("u@test.com", "Jane", null, null);
        when(loadUserPort.loadByIds(Set.of(user.getId()))).thenReturn(List.of(user));

        var card = adapter.loadCards(Set.of(user.getId())).get(user.getId());

        assertThat(card.name()).isEqualTo(SellerNamesAdapter.displayName(user)).isEqualTo("Jane");
    }

    @Test
    void loadCards_sellerWithoutUsableName_hasNullName_butKeepsItsAvatar() {
        var nameless = user("nameless@test.com", null, "  ", "https://cdn/x.png");
        when(loadUserPort.loadByIds(Set.of(nameless.getId()))).thenReturn(List.of(nameless));

        assertThat(adapter.loadCards(Set.of(nameless.getId())))
                .containsEntry(nameless.getId(), new SellerCard(null, "https://cdn/x.png"));
    }

    @Test
    void loadCards_missingOrBlankAvatar_isNull() {
        var noAvatar = user("none@test.com", "Jane", "Doe", null);
        var blankAvatar = user("blank@test.com", "John", "Roe", "  ");
        when(loadUserPort.loadByIds(Set.of(noAvatar.getId(), blankAvatar.getId())))
                .thenReturn(List.of(noAvatar, blankAvatar));

        var result = adapter.loadCards(Set.of(noAvatar.getId(), blankAvatar.getId()));

        assertThat(result.get(noAvatar.getId()).avatarUrl()).isNull();
        assertThat(result.get(blankAvatar.getId()).avatarUrl()).isNull();
    }

    @Test
    void loadCards_unknownSeller_isOmitted() {
        var unknown = UUID.randomUUID();
        when(loadUserPort.loadByIds(Set.of(unknown))).thenReturn(List.of());

        assertThat(adapter.loadCards(Set.of(unknown))).isEmpty();
    }

    @Test
    void loadCards_noIds_skipsTheLookup() {
        assertThat(adapter.loadCards(Set.of())).isEmpty();
        verifyNoInteractions(loadUserPort);
    }

    private static User user(String email, String firstName, String lastName, String avatarUrl) {
        var user = User.create(email, "hash", firstName, lastName, null, Role.SELLER);
        user.updateAvatar(avatarUrl);
        return user;
    }
}
