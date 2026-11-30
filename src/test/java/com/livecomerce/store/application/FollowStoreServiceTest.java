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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Deprecated store follow: following a store follows its owner's seller account, with the old
 * error contract (404 only for an unknown or inactive store; otherwise 204).
 */
@ExtendWith(MockitoExtension.class)
class FollowStoreServiceTest {

    @Mock LoadStorePort   loadStorePort;
    @Mock SellerFollowApi sellerFollowApi;

    @InjectMocks FollowStoreService service;

    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID USER_ID  = UUID.randomUUID();

    @Test
    void follow_activeStore_followsTheOwner_andReturnsTheOwner() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));
        when(sellerFollowApi.tryFollow(USER_ID, OWNER_ID)).thenReturn(true);

        assertThat(service.follow(STORE_ID, USER_ID)).isEqualTo(OWNER_ID);

        verify(sellerFollowApi).tryFollow(USER_ID, OWNER_ID);
    }

    /**
     * The old endpoint never looked at the owner: an active store was always followable (204).
     * An owner who is not an active SELLER, or a self-follow, is now a silent no-op instead of
     * the new endpoint's 404 / 422.
     */
    @Test
    void follow_ownerNotFollowable_isStill204NoOp_notAnError() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));
        when(sellerFollowApi.tryFollow(USER_ID, OWNER_ID)).thenReturn(false);

        assertThat(service.follow(STORE_ID, USER_ID)).isEqualTo(OWNER_ID);
    }

    @Test
    void follow_ownStore_isStill204NoOp_notAnError() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));
        when(sellerFollowApi.tryFollow(OWNER_ID, OWNER_ID)).thenReturn(false);

        assertThat(service.follow(STORE_ID, OWNER_ID)).isEqualTo(OWNER_ID);
    }

    @Test
    void follow_whenStoreNotFound_throwsStoreNotFoundException() {
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.follow(STORE_ID, USER_ID))
                .isInstanceOf(StoreNotFoundException.class);

        verifyNoInteractions(sellerFollowApi);
    }

    @Test
    void follow_whenStoreInactive_throwsStoreNotFoundException() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        store.deactivate();
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));

        assertThatThrownBy(() -> service.follow(STORE_ID, USER_ID))
                .isInstanceOf(StoreNotFoundException.class);

        verifyNoInteractions(sellerFollowApi);
    }
}
