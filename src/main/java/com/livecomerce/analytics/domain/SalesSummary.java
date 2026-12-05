package com.livecomerce.analytics.domain;

import java.math.BigDecimal;

/**
 * Seller sales summary for a date range.
 *
 * @param totalOrders      every order of the seller in the range, OPEN ones included
 * @param paidOrders       sold orders (PAID/SHIPPED/DELIVERED, see {@link com.livecomerce.shared.SaleDefinition})
 * @param cancelledOrders  CANCELLED orders
 * @param cancellationRate {@code cancelledOrders / (paidOrders + cancelledOrders)}: divided by CLOSED
 *                         orders only, so OPEN orders never count; 0.0 when there is no closed order.
 *                         Note the divisor is NOT {@code totalOrders}.
 */
public record SalesSummary(
        BigDecimal totalRevenue,
        long totalOrders,
        long paidOrders,
        long cancelledOrders,
        BigDecimal averageOrderValue,
        double cancellationRate,
        double conversionRate
) {}
