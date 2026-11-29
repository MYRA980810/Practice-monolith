package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadSellerIdentityPort.SellerIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerProfileIdentityAdapterTest {

    @Mock LoadUserPort loadUserPort;

    @InjectMocks SellerProfileIdentityAdapter adapter;

    @Test
    void loadSeller_usesTheSameDisplayNameAsTheLiveFeed_andTheAvatar() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        seller.updateAlias("jane-doe");
        seller.updateAvatar("https://cdn/avatar.png");
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadSeller(seller.getId()))
                .contains(new SellerIdentity("jane-doe", "https://cdn/avatar.png"));
    }

    @Test
    void loadSeller_withoutAlias_fallsBackToFullName() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadSeller(seller.getId())).contains(new SellerIdentity("Jane Doe", null));
    }

    @Test
    void loadSeller_withoutAnyName_hasNullDisplayName() {
        var seller = User.create("s@test.com", "hash", " ", null, null, Role.SELLER);
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadSeller(seller.getId())).contains(new SellerIdentity(null, null));
    }

    @Test
    void loadSeller_buyer_isEmpty() {
        var buyer = User.create("b@test.com", "hash", "Bob", "Buyer", null, Role.BUYER);
        when(loadUserPort.loadById(buyer.getId())).thenReturn(Optional.of(buyer));

        assertThat(adapter.loadSeller(buyer.getId())).isEmpty();
    }

    @Test
    void loadSeller_userWithoutRoleYet_isEmpty() {
        var pending = User.createFromOAuth("g@test.com", "Gina", "G", "google", "123", null);
        when(loadUserPort.loadById(pending.getId())).thenReturn(Optional.of(pending));

        assertThat(adapter.loadSeller(pending.getId())).isEmpty();
    }

    @Test
    void loadSeller_deactivatedSeller_isEmpty() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        seller.deactivate();
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadSeller(seller.getId())).isEmpty();
    }

    @Test
    void loadSeller_unknownId_isEmpty() {
        var id = UUID.randomUUID();
        when(loadUserPort.loadById(id)).thenReturn(Optional.empty());

        assertThat(adapter.loadSeller(id)).isEmpty();
    }
}
