package com.livecomerce.order.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One step of a commission curve: from {@code minMonthlyGmv} (inclusive, MXN) up to the next
 * tier's minimum (exclusive) the seller pays {@code rate} (a fraction, e.g. {@code 0.08} = 8%).
 */
public record CommissionTier(BigDecimal minMonthlyGmv, BigDecimal rate) {

    public CommissionTier {
        Objects.requireNonNull(minMonthlyGmv, "minMonthlyGmv is required");
        Objects.requireNonNull(rate, "rate is required");
    }

    /** Value equality ignoring scale, so {@code 15000} and {@code 15000.00} are the same tier. */
    @Override
    public boolean equals(Object o) {
        return o instanceof CommissionTier other
                && minMonthlyGmv.compareTo(other.minMonthlyGmv) == 0
                && rate.compareTo(other.rate) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(minMonthlyGmv.stripTrailingZeros(), rate.stripTrailingZeros());
    }
}
