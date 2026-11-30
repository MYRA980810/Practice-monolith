package com.livecomerce.store.application;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Store follower numbers are the owner's seller-follow numbers. */
@ExtendWith(MockitoExtension.class)
class GetStoreFollowersServiceTest {

    @Mock LoadStorePort   loadStorePort;
    @Mock SellerFollowApi sellerFollowApi;

    @InjectMocks GetStoreFollowersService service;

    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID USER_ID  = UUID.randomUUID();

    private final Store store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);

    @Test
    void getFollowerCount_isTheOwnersFollowerCount() {
        when(loadStorePort.loadById(store.getId())).thenReturn(Optional.of(store));
        when(sellerFollowApi.countFollowers(OWNER_ID)).thenReturn(42L);

        assertThat(service.getFollowerCount(store.getId())).isEqualTo(42L);
    }

    @Test
    void getFollowerCount_unknownStore_isZero() {
        var unknown = UUID.randomUUID();
        when(loadStorePort.loadById(unknown)).thenReturn(Optional.empty());

        assertThat(service.getFollowerCount(unknown)).isZero();
        verifyNoInteractions(sellerFollowApi);
    }

    @Test
    void isFollowing_isWhetherTheUserFollowsTheOwner() {
        when(loadStorePort.loadById(store.getId())).thenReturn(Optional.of(store));
        when(sellerFollowApi.isFollowing(USER_ID, OWNER_ID)).thenReturn(true);

        assertThat(service.isFollowing(store.getId(), USER_ID)).isTrue();
    }

    @Test
    void isFollowing_unknownStore_isFalse() {
        var unknown = UUID.randomUUID();
        when(loadStorePort.loadById(unknown)).thenReturn(Optional.empty());

        assertThat(service.isFollowing(unknown, USER_ID)).isFalse();
        verifyNoInteractions(sellerFollowApi);
    }

    @Test
    void getFollowerCounts_mapsEachStoreToItsOwnersCount_inTwoQueries() {
        var otherOwner = UUID.randomUUID();
        var other = Store.create(otherOwner, "Otra", "otra", null, null);
        when(loadStorePort.loadByIds(Set.of(store.getId(), other.getId()))).thenReturn(List.of(store, other));
        when(sellerFollowApi.countFollowers(Set.of(OWNER_ID, otherOwner))).thenReturn(Map.of(OWNER_ID, 7L));

        var counts = service.getFollowerCounts(Set.of(store.getId(), other.getId()));

        // Like before, a store without followers is absent (callers default it).
        assertThat(counts).containsExactly(Map.entry(store.getId(), 7L));
    }

    @Test
    void getFollowerCounts_emptyInput_isEmptyWithoutQueries() {
        assertThat(service.getFollowerCounts(Set.of())).isEmpty();

        verifyNoInteractions(loadStorePort, sellerFollowApi);
    }

    @Test
    void findOwnerId_isTheStoresUser() {
        when(loadStorePort.loadById(store.getId())).thenReturn(Optional.of(store));

        assertThat(service.findOwnerId(store.getId())).contains(OWNER_ID);
    }
}
