package com.livecomerce.catalog.application;

import com.livecomerce.catalog.LoadCartProductInfoPort;
import com.livecomerce.catalog.LoadCartProductInfoPort.CartLineRef;
import com.livecomerce.catalog.LoadCartProductInfoPort.CartProductInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderableProductAdapterTest {

    @Mock LoadCartProductInfoPort loadCartProductInfoPort;

    @InjectMocks OrderableProductAdapter adapter;

    private static final UUID PRODUCT_ID = UUID.randomUUID();
    private static final UUID VARIANT_ID = UUID.randomUUID();
    private static final UUID STORE_ID   = UUID.randomUUID();
    private static final CartLineRef REF = new CartLineRef(PRODUCT_ID, VARIANT_ID);

    @Test
    void findOrderable_mapsTheCatalogSnapshot() {
        when(loadCartProductInfoPort.loadForCart(Set.of(REF))).thenReturn(Map.of(REF, new CartProductInfo(
                PRODUCT_ID, VARIANT_ID, STORE_ID, "Playera", "http://img", new BigDecimal("249.00"), "MXN",
                7, true, false, true)));

        var product = adapter.findOrderable(PRODUCT_ID, VARIANT_ID).orElseThrow();

        assertThat(product.productId()).isEqualTo(PRODUCT_ID);
        assertThat(product.variantId()).isEqualTo(VARIANT_ID);
        assertThat(product.storeId()).isEqualTo(STORE_ID);
        assertThat(product.name()).isEqualTo("Playera");
        assertThat(product.unitPrice()).isEqualByComparingTo("249.00");
        assertThat(product.currency()).isEqualTo("MXN");
        assertThat(product.active()).isTrue();
        assertThat(product.paused()).isFalse();
        assertThat(product.exclusiveToActiveLive()).isTrue();
    }

    @Test
    void findOrderable_unknownOrUnresolvableLine_isEmpty_failClosed() {
        when(loadCartProductInfoPort.loadForCart(Set.of(REF))).thenReturn(Map.of());

        assertThat(adapter.findOrderable(PRODUCT_ID, VARIANT_ID)).isEmpty();
    }
}
