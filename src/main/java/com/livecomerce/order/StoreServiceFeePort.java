package com.livecomerce.order;

import java.math.BigDecimal;

/**
 * Cross-module port letting {@code cart} disclose the buyer service fee of a store checkout before
 * the buyer checks out (PROFECO art. 7 Bis: the full price is shown up front). Every store in a
 * cart checks out as its own STORE order, and each charges this fee once.
 *
 * <p>Same "root-package interface implemented by a package-private application-layer adapter in
 * the owning module" shape as {@link PlaceCartOrderPort}.
 */
public interface StoreServiceFeePort {

    /** The fee (MXN, scale 2) one STORE order charges its buyer. */
    BigDecimal storeOrderServiceFee();
}
