package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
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
class SellerAvatarsAdapterTest {

    @Mock LoadUserPort loadUserPort;

    @InjectMocks SellerAvatarsAdapter adapter;

    @Test
    void loadAvatarUrls_returnsEachSellersAvatar_fromOneBatchLookup() {
        var jane = seller("jane@test.com", "https://cdn/jane.png");
        var john = seller("john@test.com", "https://cdn/john.png");
        when(loadUserPort.loadByIds(Set.of(jane.getId(), john.getId()))).thenReturn(List.of(jane, john));

        var result = adapter.loadAvatarUrls(Set.of(jane.getId(), john.getId()));

        assertThat(result)
                .containsEntry(jane.getId(), "https://cdn/jane.png")
                .containsEntry(john.getId(), "https://cdn/john.png");
        verify(loadUserPort, times(1)).loadByIds(any());
    }

    @Test
    void loadAvatarUrls_sellerWithoutAvatar_isOmitted() {
        var noAvatar = seller("none@test.com", null);
        var blankAvatar = seller("blank@test.com", "  ");
        when(loadUserPort.loadByIds(Set.of(noAvatar.getId(), blankAvatar.getId())))
                .thenReturn(List.of(noAvatar, blankAvatar));

        var result = adapter.loadAvatarUrls(Set.of(noAvatar.getId(), blankAvatar.getId()));

        assertThat(result).isEmpty();
    }

    @Test
    void loadAvatarUrls_unknownSeller_isOmitted() {
        var unknown = UUID.randomUUID();
        when(loadUserPort.loadByIds(Set.of(unknown))).thenReturn(List.of());

        assertThat(adapter.loadAvatarUrls(Set.of(unknown))).isEmpty();
    }

    @Test
    void loadAvatarUrls_noIds_skipsTheLookup() {
        assertThat(adapter.loadAvatarUrls(Set.of())).isEmpty();
        verifyNoInteractions(loadUserPort);
    }

    private static User seller(String email, String avatarUrl) {
        var user = User.create(email, "hash", "Jane", "Doe", null, Role.SELLER);
        user.updateAvatar(avatarUrl);
        return user;
    }
}
