package com.livecomerce.store.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerStorePort.SellerStore;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.application.port.out.SellerAddressPort;
import com.livecomerce.store.domain.AddressType;
import com.livecomerce.store.domain.SellerAddress;
import com.livecomerce.store.domain.Store;
import com.livecomerce.store.domain.SuspensionReason;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SellerProfileStoreAdaptersTest {

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Nested
    @ExtendWith(MockitoExtension.class)
    class City {

        @Mock SellerAddressPort sellerAddressPort;

        @InjectMocks SellerProfileCityAdapter adapter;

        @Test
        void loadDefaultAddressCity_returnsOnlyTheCityOfTheDefaultAddress() {
            var address = SellerAddress.create(SELLER_ID, "Av. Siempre Viva", "742", null, "Centro",
                    "Guadalajara", "Jalisco", "44100", "MEX", null, null, AddressType.values()[0]);
            when(sellerAddressPort.loadDefaultByUserId(SELLER_ID)).thenReturn(Optional.of(address));

            assertThat(adapter.loadDefaultAddressCity(SELLER_ID)).contains("Guadalajara");
        }

        @Test
        void loadDefaultAddressCity_withoutDefaultAddress_isEmpty() {
            when(sellerAddressPort.loadDefaultByUserId(SELLER_ID)).thenReturn(Optional.empty());

            assertThat(adapter.loadDefaultAddressCity(SELLER_ID)).isEmpty();
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    class PublicStore {

        @Mock LoadStorePort loadStorePort;

        @InjectMocks SellerProfileStoreAdapter adapter;

        private Store store() {
            return Store.create(SELLER_ID, "Jane Shop", "jane-shop", null, null);
        }

        @Test
        void loadPublicStore_openStore_isOpenForSales() {
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.of(store()));

            assertThat(adapter.loadPublicStore(SELLER_ID)).contains(new SellerStore("jane-shop", "Jane Shop", true));
        }

        @Test
        void loadPublicStore_temporarilyClosedStore_isReturnedButNotOpenForSales() {
            var store = store();
            store.closeTemporarily();
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.of(store));

            assertThat(adapter.loadPublicStore(SELLER_ID)).contains(new SellerStore("jane-shop", "Jane Shop", false));
        }

        @Test
        void loadPublicStore_noStore_isEmpty() {
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.empty());

            assertThat(adapter.loadPublicStore(SELLER_ID)).isEmpty();
        }

        @Test
        void loadPublicStore_deactivatedStore_isEmpty() {
            var store = store();
            store.deactivate();
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.of(store));

            assertThat(adapter.loadPublicStore(SELLER_ID)).isEmpty();
        }

        @Test
        void loadPublicStore_suspendedStore_isEmpty() {
            var store = store();
            store.suspend(SuspensionReason.POLICY_VIOLATION);
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.of(store));

            assertThat(adapter.loadPublicStore(SELLER_ID)).isEmpty();
        }

        @Test
        void loadPublicStores_keysEachVisibleStoreByItsSeller_andOmitsHiddenOnes() {
            var otherSeller = UUID.randomUUID();
            var suspendedSeller = UUID.randomUUID();
            var deactivatedSeller = UUID.randomUUID();
            var withoutStore = UUID.randomUUID();
            var closed = Store.create(otherSeller, "Other", "other", null, null);
            closed.closeTemporarily();
            var suspended = Store.create(suspendedSeller, "Suspended", "suspended", null, null);
            suspended.suspend(SuspensionReason.POLICY_VIOLATION);
            var deactivated = Store.create(deactivatedSeller, "Gone", "gone", null, null);
            deactivated.deactivate();
            var sellers = List.of(SELLER_ID, otherSeller, suspendedSeller, deactivatedSeller, withoutStore);
            when(loadStorePort.loadByUserIds(sellers)).thenReturn(List.of(store(), closed, suspended, deactivated));

            assertThat(adapter.loadPublicStores(sellers)).isEqualTo(Map.of(
                    SELLER_ID, new SellerStore("jane-shop", "Jane Shop", true),
                    otherSeller, new SellerStore("other", "Other", false)));
        }

        @Test
        void loadPublicStores_withNoSellers_isEmpty_withoutQuerying() {
            assertThat(adapter.loadPublicStores(List.of())).isEmpty();

            verifyNoInteractions(loadStorePort);
        }

        @Test
        void loadPublicStore_suspendedAndTemporarilyClosedStore_isEmpty() {
            var store = store();
            store.closeTemporarily();
            store.suspend(SuspensionReason.POLICY_VIOLATION);
            when(loadStorePort.loadByUserId(SELLER_ID)).thenReturn(Optional.of(store));

            assertThat(adapter.loadPublicStore(SELLER_ID)).isEmpty();
        }
    }
}
