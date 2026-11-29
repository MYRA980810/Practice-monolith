package com.livecomerce.order.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The flat service fee the buyer pays per order, on top of the products. Only
 * {@link SalesChannel#STORE} orders pay it; {@link SalesChannel#LIVE} orders never do.
 *
 * <p>The fee is a platform charge to the buyer: it is not part of the seller's GMV nor of the
 * commission base (both are the paid products subtotal, see {@link Order#paidSubtotal()}).
 *
 * @param storeOrderFee fee per STORE order in the order currency (MXN), {@code >= 0}, at most two
 *                      decimals; normalized to scale 2
 */
public record BuyerServiceFeePolicy(BigDecimal storeOrderFee) {

    private static final BigDecimal NO_FEE = BigDecimal.ZERO.setScale(2);

    public BuyerServiceFeePolicy {
        storeOrderFee = validFee(storeOrderFee);
    }

    /** The fee an order opened on {@code channel} charges its buyer. */
    public BigDecimal feeFor(SalesChannel channel) {
        return channel == SalesChannel.STORE ? storeOrderFee : NO_FEE;
    }

    private static BigDecimal validFee(BigDecimal fee) {
        if (fee == null) {
            throw new IllegalArgumentException("The STORE buyer service fee is required");
        }
        if (fee.signum() < 0) {
            throw new IllegalArgumentException("The STORE buyer service fee cannot be negative: " + fee);
        }
        if (fee.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("The STORE buyer service fee has more than 2 decimals: " + fee);
        }
        return fee.setScale(2, RoundingMode.UNNECESSARY);
    }
}
