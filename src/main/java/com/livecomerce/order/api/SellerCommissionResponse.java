package com.livecomerce.order.api;

import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase.ChannelCommission;
import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase.SellerCommission;
import com.livecomerce.order.domain.SalesChannel;

import java.math.BigDecimal;

/** GET /api/seller/commission: the caller's current tier per channel. */
public record SellerCommissionResponse(
        String currency,
        int windowDays,
        Channel live,
        Channel store
) {
    /**
     * @param nextTierThreshold monthly-average GMV that reaches the next tier; null at the top tier
     * @param nextTierRate      the next tier's rate; null at the top tier
     */
    public record Channel(
            SalesChannel channel,
            BigDecimal rate,
            BigDecimal gmv90d,
            BigDecimal monthlyAverageGmv,
            BigDecimal nextTierThreshold,
            BigDecimal nextTierRate
    ) {
        static Channel from(ChannelCommission c) {
            return new Channel(c.channel(), c.rate(), c.gmv90d(), c.monthlyAverageGmv(),
                    c.nextTierThreshold(), c.nextTierRate());
        }
    }

    static SellerCommissionResponse from(SellerCommission commission) {
        return new SellerCommissionResponse(
                commission.currency(),
                commission.windowDays(),
                Channel.from(commission.live()),
                Channel.from(commission.store()));
    }
}
