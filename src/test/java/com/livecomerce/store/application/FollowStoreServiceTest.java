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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Deprecated store follow: following a store follows its owner's seller account. */
@ExtendWith(MockitoExtension.class)
class FollowStoreServiceTest {

    @Mock LoadStorePort   loadStorePort;
    @Mock SellerFollowApi sellerFollowApi;

    @InjectMocks FollowStoreService service;

    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID USER_ID  = UUID.randomUUID();

    @Test
    void follow_activeStore_followsTheOwner() {
        var store = Store.create(OWNER_ID, "Tienda", "tienda", null, null);
        when(loadStorePort.loadById(STORE_ID)).thenReturn(Optional.of(store));

        service.follow(STORE_ID, USER_ID);

        verify(sellerFollowApi).follow(USER_ID, OWNER_ID);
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
