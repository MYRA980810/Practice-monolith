package com.livecomerce.order.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The continuous commission curves, one per {@link SalesChannel}. A pure function: given a channel
 * and the seller's monthly-average GMV in that channel, it answers the rate the seller pays.
 *
 * <ul>
 *   <li>Monthly-average GMV = GMV of the last {@value #GMV_WINDOW_DAYS} days ÷ 3
 *       ({@link #monthlyAverage}).</li>
 *   <li>Each threshold belongs to the next tier: exactly 15,000 already pays the 15,000 tier.</li>
 * </ul>
 *
 * The curves come from configuration and are validated here, so a bad curve stops the application
 * at startup instead of mispricing orders: every channel has tiers, the first starts at 0,
 * thresholds are strictly ascending with at most 2 decimals, and every rate is in (0, 1) with at
 * most 4 decimals (it is stored as {@code orders.commission_rate NUMERIC(5,4)}).
 */
public final class CommissionSchedule {

    /** Days of sales history that set the tier. */
    public static final int GMV_WINDOW_DAYS = 90;

    private static final BigDecimal MONTHS_IN_WINDOW = BigDecimal.valueOf(3);
    private static final int MONEY_SCALE = 2;
    private static final int RATE_SCALE  = 4;

    private final Map<SalesChannel, List<CommissionTier>> tiersByChannel;

    public CommissionSchedule(Map<SalesChannel, List<CommissionTier>> tiersByChannel) {
        Objects.requireNonNull(tiersByChannel, "tiersByChannel is required");
        var copy = new EnumMap<SalesChannel, List<CommissionTier>>(SalesChannel.class);
        for (var channel : SalesChannel.values()) {
            var tiers = tiersByChannel.get(channel);
            validate(channel, tiers);
            copy.put(channel, List.copyOf(tiers));
        }
        this.tiersByChannel = copy;
    }

    /**
     * Monthly-average GMV of a {@value #GMV_WINDOW_DAYS}-day GMV: divided by 3 and truncated to the
     * cent. Truncating (never rounding up) keeps a seller just below a threshold in the lower tier:
     * 44,999.99 ÷ 3 = 14,999.9966… → 14,999.99, still below 15,000.
     */
    public static BigDecimal monthlyAverage(BigDecimal gmvInWindow) {
        Objects.requireNonNull(gmvInWindow, "gmvInWindow is required");
        return gmvInWindow.divide(MONTHS_IN_WINDOW, MONEY_SCALE, RoundingMode.DOWN);
    }

    /** The rate a seller with this monthly-average GMV pays on this channel. */
    public BigDecimal rateFor(SalesChannel channel, BigDecimal monthlyGmv) {
        return tierFor(channel, monthlyGmv).rate();
    }

    /** The tier this monthly-average GMV falls in: the highest one whose minimum it reaches. */
    public CommissionTier tierFor(SalesChannel channel, BigDecimal monthlyGmv) {
        var tiers = tiers(channel);
        return tiers.get(tierIndex(tiers, monthlyGmv));
    }

    /** The tier after the current one, or {@code null} when the seller is already at the top. */
    public CommissionTier nextTier(SalesChannel channel, BigDecimal monthlyGmv) {
        var tiers = tiers(channel);
        int next = tierIndex(tiers, monthlyGmv) + 1;
        return next < tiers.size() ? tiers.get(next) : null;
    }

    public List<CommissionTier> tiers(SalesChannel channel) {
        return tiersByChannel.get(Objects.requireNonNull(channel, "channel is required"));
    }

    private static int tierIndex(List<CommissionTier> tiers, BigDecimal monthlyGmv) {
        Objects.requireNonNull(monthlyGmv, "monthlyGmv is required");
        if (monthlyGmv.signum() < 0) {
            throw new IllegalArgumentException("monthlyGmv cannot be negative: " + monthlyGmv);
        }
        int index = 0;
        for (int i = 1; i < tiers.size(); i++) {
            if (monthlyGmv.compareTo(tiers.get(i).minMonthlyGmv()) >= 0) {
                index = i;
            }
        }
        return index;
    }

    private static void validate(SalesChannel channel, List<CommissionTier> tiers) {
        if (tiers == null || tiers.isEmpty()) {
            throw new IllegalArgumentException("Commission tiers for " + channel + " are missing");
        }
        if (tiers.getFirst().minMonthlyGmv().signum() != 0) {
            throw new IllegalArgumentException(
                    "Commission tiers for " + channel + " must start at 0, got " + tiers.getFirst().minMonthlyGmv());
        }
        BigDecimal previous = null;
        for (var tier : tiers) {
            var min = tier.minMonthlyGmv();
            if (previous != null && min.compareTo(previous) <= 0) {
                throw new IllegalArgumentException("Commission tier thresholds for " + channel
                        + " must be strictly ascending: " + min + " after " + previous);
            }
            if (decimals(min) > MONEY_SCALE) {
                throw new IllegalArgumentException("Commission tier threshold " + min + " for " + channel
                        + " has more than " + MONEY_SCALE + " decimals");
            }
            var rate = tier.rate();
            if (rate.signum() <= 0 || rate.compareTo(BigDecimal.ONE) >= 0) {
                throw new IllegalArgumentException("Commission rate " + rate + " for " + channel
                        + " must be strictly between 0 and 1");
            }
            if (decimals(rate) > RATE_SCALE) {
                throw new IllegalArgumentException("Commission rate " + rate + " for " + channel
                        + " has more than " + RATE_SCALE + " decimals");
            }
            previous = min;
        }
    }

    private static int decimals(BigDecimal value) {
        return Math.max(0, value.stripTrailingZeros().scale());
    }
}
