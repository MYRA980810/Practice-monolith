package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort.SellerDirectoryIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryIdentityAdapterTest {

    @Mock LoadUserPort loadUserPort;
    @InjectMocks SellerDirectoryIdentityAdapter adapter;

    @Test
    void loadIdentity_activeSellerWithACompleteProfile_isEligible_andUsesTheSharedDisplayName() {
        var seller = completeSeller();
        seller.updateAlias("jane-doe");
        seller.updateAvatar("https://cdn/jane.png");
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadIdentity(seller.getId())).contains(new SellerDirectoryIdentity(
                "jane-doe", "https://cdn/jane.png", "jane-doe", "Jane", "Doe", true, seller.getCreatedAt()));
    }

    @Test
    void loadIdentity_incompleteProfile_isListedButNotEligible() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadIdentity(seller.getId()))
                .hasValueSatisfying(identity -> {
                    assertThat(identity.eligible()).isFalse();
                    assertThat(identity.displayName()).isEqualTo("Jane Doe");
                });
    }

    @Test
    void loadIdentity_deactivatedSeller_isNotEligible() {
        var seller = completeSeller();
        seller.deactivate();
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadIdentity(seller.getId()))
                .hasValueSatisfying(identity -> assertThat(identity.eligible()).isFalse());
    }

    @Test
    void loadIdentity_withoutAnyName_hasNullDisplayName() {
        var seller = User.create("s@test.com", "hash", " ", "", null, Role.SELLER);
        when(loadUserPort.loadById(seller.getId())).thenReturn(Optional.of(seller));

        assertThat(adapter.loadIdentity(seller.getId()))
                .hasValueSatisfying(identity -> assertThat(identity.displayName()).isNull());
    }

    @Test
    void loadIdentity_buyerOrUnknownUser_isEmpty() {
        var buyer = User.create("b@test.com", "hash", "Bob", "Buyer", null, Role.BUYER);
        var unknown = UUID.randomUUID();
        when(loadUserPort.loadById(buyer.getId())).thenReturn(Optional.of(buyer));
        when(loadUserPort.loadById(unknown)).thenReturn(Optional.empty());

        assertThat(adapter.loadIdentity(buyer.getId())).isEmpty();
        assertThat(adapter.loadIdentity(unknown)).isEmpty();
    }

    @Test
    void listSellerIds_delegatesTheKeysetPage() {
        var after = UUID.randomUUID();
        var page = List.of(UUID.randomUUID(), UUID.randomUUID());
        when(loadUserPort.loadSellerIdsAfter(after, 2)).thenReturn(page);

        assertThat(adapter.listSellerIds(after, 2)).isEqualTo(page);
    }

    private static User completeSeller() {
        var seller = User.create("s@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        seller.markAddressRequirementMet();
        seller.markPaymentRequirementMet();
        return seller;
    }
}
