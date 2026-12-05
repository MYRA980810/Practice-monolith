package com.livecomerce.order.application;

import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase;
import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.domain.CommissionSchedule;
import com.livecomerce.order.domain.SalesChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetSellerCommissionService implements GetSellerCommissionUseCase {

    private static final String CURRENCY = "MXN";

    private final LoadSellerGmvPort loadSellerGmvPort;
    private final LoadCommissionSchedulePort loadCommissionSchedulePort;

    @Override
    public SellerCommission getCommission(UUID sellerId) {
        var since = OffsetDateTime.now().minusDays(CommissionSchedule.GMV_WINDOW_DAYS);
        return new SellerCommission(
                CURRENCY,
                CommissionSchedule.GMV_WINDOW_DAYS,
                channelCommission(sellerId, SalesChannel.LIVE, since),
                channelCommission(sellerId, SalesChannel.STORE, since));
    }

    private ChannelCommission channelCommission(UUID sellerId, SalesChannel channel, OffsetDateTime since) {
        // Nothing is excluded: this is the history the seller's next sale would be priced on.
        var gmv      = loadSellerGmvPort.sumPaidGmv(sellerId, channel, since, null);
        var monthly  = CommissionSchedule.monthlyAverage(gmv);
        var schedule = loadCommissionSchedulePort.loadCommissionSchedule();
        var next     = schedule.nextTier(channel, monthly);
        return new ChannelCommission(
                channel,
                schedule.rateFor(channel, monthly),
                gmv,
                monthly,
                next != null ? next.minMonthlyGmv() : null,
                next != null ? next.rate() : null);
    }
}
