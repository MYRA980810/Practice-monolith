package com.livecomerce.analytics.application.port.in;

import com.livecomerce.analytics.domain.PaymentMethodBreakdown;
import com.livecomerce.analytics.domain.RevenueByPeriod;
import com.livecomerce.analytics.domain.SalesSummary;
import com.livecomerce.analytics.domain.Period;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Sales metrics of one seller ({@code orders.seller_id}), whether or not it has a store. */
public interface GetSalesMetricsUseCase {

    SalesSummary getSummary(SalesQuery query);

    List<RevenueByPeriod> getRevenueByPeriod(RevenueQuery query);

    List<PaymentMethodBreakdown> getPaymentMethodBreakdown(SalesQuery query);

    BigDecimal getCommission(SalesQuery query);

    record SalesQuery(UUID sellerId, OffsetDateTime from, OffsetDateTime to) {}

    record RevenueQuery(UUID sellerId, Period period, OffsetDateTime from, OffsetDateTime to) {}
}
