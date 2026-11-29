package com.livecomerce.catalog.application;

import com.livecomerce.catalog.LoadCartProductInfoPort;
import com.livecomerce.catalog.LoadCartProductInfoPort.CartLineRef;
import com.livecomerce.order.LoadOrderableProductPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Implements {@code order}'s {@link LoadOrderableProductPort} on top of the cart hydration
 * ({@link LoadCartProductInfoPort}), so a single store purchase and a cart checkout read price,
 * store and live exclusivity the same way, with the same fail-closed contract.
 */
@Component
@RequiredArgsConstructor
class OrderableProductAdapter implements LoadOrderableProductPort {

    private final LoadCartProductInfoPort loadCartProductInfoPort;

    @Override
    public Optional<OrderableProduct> findOrderable(UUID productId, UUID variantId) {
        var ref = new CartLineRef(productId, variantId);
        return Optional.ofNullable(loadCartProductInfoPort.loadForCart(Set.of(ref)).get(ref))
                .map(info -> new OrderableProduct(
                        info.productId(),
                        info.variantId(),
                        info.storeId(),
                        info.name(),
                        info.unitPrice(),
                        info.currency(),
                        info.active(),
                        info.paused(),
                        info.exclusiveToActiveLive()));
    }
}
