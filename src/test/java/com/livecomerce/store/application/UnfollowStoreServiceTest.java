package com.livecomerce.store.application;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Deprecated store unfollow: unfollowing a store unfollows its owner's seller account. */
@ExtendWith(MockitoExtension.class)
class UnfollowStoreServiceTest {

    @Mock LoadStorePort   loadStorePort;
    @Mock SellerFollowApi sellerFollowApi;

    @InjectMocks UnfollowStoreService service;

    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID USER_ID  = UUID.randomUUID();

    @Test
    void unfollow_unfollowsTheOwner_evenIfTheStoreIsInactive_andReturnsTheOwner() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        store.deactivate();
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));

        assertThat(service.unfollow(STORE_ID, USER_ID)).contains(OWNER_ID);

        verify(sellerFollowApi).unfollow(USER_ID, OWNER_ID);
    }

    @Test
    void unfollow_unknownStore_isNoOp() {
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.empty());

        assertThat(service.unfollow(STORE_ID, USER_ID)).isEmpty();

        verifyNoInteractions(sellerFollowApi);
    }
}
