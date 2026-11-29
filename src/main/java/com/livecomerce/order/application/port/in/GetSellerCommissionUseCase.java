package com.livecomerce.order.application.port.in;

import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;
import java.util.UUID;

/** The seller's current commission tier per channel: the rate their next sale would be frozen at. */
public interface GetSellerCommissionUseCase {

    SellerCommission getCommission(UUID sellerId);

    record SellerCommission(String currency, int windowDays, ChannelCommission live, ChannelCommission store) {}

    /**
     * @param rate              current tier rate (fraction, e.g. 0.08)
     * @param gmv90d            GMV of the last {@code windowDays} days in this channel
     * @param monthlyAverageGmv {@code gmv90d ÷ 3}, truncated to the cent — what picks the tier
     * @param nextTierThreshold monthly-average GMV that reaches the next tier; null at the top tier
     * @param nextTierRate      rate of the next tier; null at the top tier
     */
    record ChannelCommission(SalesChannel channel, BigDecimal rate, BigDecimal gmv90d,
                             BigDecimal monthlyAverageGmv, BigDecimal nextTierThreshold,
                             BigDecimal nextTierRate) {}
}
