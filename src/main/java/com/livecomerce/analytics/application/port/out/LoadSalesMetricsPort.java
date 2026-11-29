package com.livecomerce.analytics.application.port.out;

import com.livecomerce.analytics.domain.PaymentMethodBreakdown;
import com.livecomerce.analytics.domain.RevenueByPeriod;
import com.livecomerce.analytics.domain.SalesSummary;
import com.livecomerce.analytics.domain.Period;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface LoadSalesMetricsPort {

    SalesSummary loadSummary(UUID sellerId, OffsetDateTime from, OffsetDateTime to);

    List<RevenueByPeriod> loadRevenueByPeriod(UUID sellerId, Period period, OffsetDateTime from, OffsetDateTime to);

    List<PaymentMethodBreakdown> loadPaymentMethodBreakdown(UUID sellerId, OffsetDateTime from, OffsetDateTime to);

    /** Sum of the commission frozen on the seller's orders paid in [from, to); orders paid before it existed count as 0. */
    BigDecimal loadCommission(UUID sellerId, OffsetDateTime from, OffsetDateTime to);
}
