package com.livecomerce.analytics.infrastructure.persistence;

import com.livecomerce.analytics.application.port.out.LoadChannelMetricsPort;
import com.livecomerce.analytics.application.port.out.LoadProductMetricsPort;
import com.livecomerce.analytics.application.port.out.LoadRecentSalesVolumePort;
import com.livecomerce.analytics.application.port.out.LoadSalesMetricsPort;
import com.livecomerce.analytics.application.port.out.LoadStockMetricsPort;
import com.livecomerce.analytics.domain.ChannelComparison;
import com.livecomerce.analytics.domain.ConversionRate;
import com.livecomerce.analytics.domain.DeadStockItem;
import com.livecomerce.analytics.domain.LivePerformance;
import com.livecomerce.analytics.domain.PaymentMethodBreakdown;
import com.livecomerce.analytics.domain.RevenueByPeriod;
import com.livecomerce.analytics.domain.SalesSummary;
import com.livecomerce.analytics.domain.StockAlert;
import com.livecomerce.analytics.domain.TopProduct;
import com.livecomerce.analytics.domain.Period;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.livecomerce.shared.SaleDefinition.NON_SALE_ITEM_TYPE;
import static com.livecomerce.shared.SaleDefinition.SOLD_ITEM_STATUS;
import static com.livecomerce.shared.SaleDefinition.SOLD_ORDER_STATUSES;

@Component
@RequiredArgsConstructor
class AnalyticsPersistenceAdapter implements LoadSalesMetricsPort, LoadChannelMetricsPort,
        LoadProductMetricsPort, LoadStockMetricsPort, LoadRecentSalesVolumePort {

    private final SalesMetricsRepository salesMetricsRepository;
    private final ChannelMetricsRepository channelMetricsRepository;
    private final ProductMetricsRepository productMetricsRepository;
    private final StockMetricsRepository stockMetricsRepository;

    // --- Sales ---

    @Override
    public SalesSummary loadSummary(UUID sellerId, OffsetDateTime from, OffsetDateTime to) {
        // An aggregate without GROUP BY always returns exactly one row. A bare Object[] return type
        // would make Spring Data wrap that row in another array.
        Object[] row = salesMetricsRepository.findSalesSummary(sellerId, from, to,
                SOLD_ORDER_STATUSES, SOLD_ITEM_STATUS, NON_SALE_ITEM_TYPE).get(0);

        var totalRevenue = toBigDecimal(row[0]);
        long totalOrders = toLong(row[1]);
        long paidOrders = toLong(row[2]);
        long cancelledOrders = toLong(row[3]);

        var aov = paidOrders > 0
                ? totalRevenue.divide(BigDecimal.valueOf(paidOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // Divided by CLOSED orders only (sold + cancelled): OPEN orders have no outcome yet, so they
        // count in totalOrders but not in the rate's divisor.
        long closedOrders = paidOrders + cancelledOrders;
        double cancellationRate = closedOrders > 0
                ? (double) cancelledOrders / closedOrders
                : 0.0;

        long totalItems = salesMetricsRepository.countTotalItems(sellerId, from, to);
        long paidItems = salesMetricsRepository.countPaidItems(sellerId, from, to);

        double conversionRate = totalItems > 0
                ? (double) paidItems / totalItems
                : 0.0;

        return new SalesSummary(totalRevenue, totalOrders, paidOrders, cancelledOrders,
                aov, cancellationRate, conversionRate);
    }

    @Override
    public List<RevenueByPeriod> loadRevenueByPeriod(UUID sellerId, Period period,
                                                      OffsetDateTime from, OffsetDateTime to) {
        String periodStr = period.name().toLowerCase().replace("ly", "");
        if ("dai".equals(periodStr)) periodStr = "day";

        List<Object[]> rows = salesMetricsRepository.findRevenueByPeriod(sellerId, periodStr, from, to,
                SOLD_ORDER_STATUSES, SOLD_ITEM_STATUS, NON_SALE_ITEM_TYPE);

        return rows.stream()
                .map(row -> new RevenueByPeriod(
                        row[0].toString(),
                        toBigDecimal(row[1]),
                        toLong(row[2])
                ))
                .toList();
    }

    @Override
    public List<PaymentMethodBreakdown> loadPaymentMethodBreakdown(UUID sellerId,
                                                                     OffsetDateTime from,
                                                                     OffsetDateTime to) {
        return salesMetricsRepository.findPaymentMethodBreakdown(sellerId, from, to).stream()
                .map(row -> new PaymentMethodBreakdown(
                        (String) row[0],
                        toLong(row[1]),
                        toBigDecimal(row[2])
                ))
                .toList();
    }

    @Override
    public BigDecimal loadCommission(UUID sellerId, OffsetDateTime from, OffsetDateTime to) {
        Object result = salesMetricsRepository.findCommission(sellerId, from, to);
        return result != null ? toBigDecimal(result) : BigDecimal.ZERO;
    }

    // --- Channels ---

    @Override
    public ChannelComparison loadChannelComparison(UUID sellerId, OffsetDateTime from, OffsetDateTime to) {
        Object[] row = channelMetricsRepository.findChannelComparison(sellerId, from, to,
                SOLD_ORDER_STATUSES, SOLD_ITEM_STATUS, NON_SALE_ITEM_TYPE).get(0);

        var storeRevenue = toBigDecimal(row[0]);
        long storeOrders = toLong(row[1]);
        var liveRevenue = toBigDecimal(row[2]);
        long liveOrders = toLong(row[3]);

        var storeAov = storeOrders > 0
                ? storeRevenue.divide(BigDecimal.valueOf(storeOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        var liveAov = liveOrders > 0
                ? liveRevenue.divide(BigDecimal.valueOf(liveOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return new ChannelComparison(storeRevenue, storeOrders, storeAov,
                liveRevenue, liveOrders, liveAov);
    }

    @Override
    public List<LivePerformance> loadLivePerformances(UUID sellerId, OffsetDateTime from, OffsetDateTime to) {
        return channelMetricsRepository.findLivePerformances(sellerId, from, to).stream()
                .map(row -> {
                    var liveId = (UUID) row[0];
                    var title = (String) row[1];
                    var revenue = toBigDecimal(row[2]);
                    long unitsSold = toLong(row[3]);
                    int peakViewers = ((Number) row[4]).intValue();
                    long totalAllocated = toLong(row[5]);

                    var revenuePerViewer = peakViewers > 0
                            ? revenue.divide(BigDecimal.valueOf(peakViewers), 2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO;
                    double conversionRate = ConversionRate.compute(unitsSold, totalAllocated);

                    return new LivePerformance(liveId, title, revenue, unitsSold,
                            peakViewers, revenuePerViewer, conversionRate);
                })
                .toList();
    }

    // --- Products ---

    @Override
    public List<TopProduct> loadTopProducts(UUID sellerId, String metric, UUID categoryId,
                                             int limit, OffsetDateTime from, OffsetDateTime to) {
        List<Object[]> rows = "UNITS".equalsIgnoreCase(metric)
                ? productMetricsRepository.findTopByUnits(sellerId, categoryId, limit, from, to)
                : productMetricsRepository.findTopByRevenue(sellerId, categoryId, limit, from, to);

        return rows.stream()
                .map(row -> new TopProduct(
                        (UUID) row[0],
                        (String) row[1],
                        toLong(row[2]),
                        toBigDecimal(row[3])
                ))
                .toList();
    }

    // --- Stock ---

    @Override
    public List<DeadStockItem> loadDeadStock(UUID storeId, int notSoldInDays) {
        return stockMetricsRepository.findDeadStock(storeId, notSoldInDays).stream()
                .map(row -> new DeadStockItem(
                        (UUID) row[0],
                        (String) row[1],
                        ((Number) row[2]).intValue(),
                        toBigDecimal(row[3]),
                        toOffsetDateTime(row[4])
                ))
                .toList();
    }

    @Override
    public List<StockAlert> loadStockAlerts(UUID storeId) {
        return stockMetricsRepository.findStockAlerts(storeId).stream()
                .map(row -> new StockAlert(
                        (UUID) row[0],
                        (String) row[1],
                        (UUID) row[2],
                        (String) row[3],
                        ((Number) row[4]).intValue(),
                        (String) row[5]
                ))
                .toList();
    }

    // --- Ranking ---

    @Override
    public Map<UUID, BigDecimal> loadRecentSalesVolume(Collection<UUID> storeIds, OffsetDateTime from, OffsetDateTime to) {
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BigDecimal> volumes = new HashMap<>();
        for (Object[] row : salesMetricsRepository.findRecentSalesVolumeByStores(storeIds, from, to)) {
            volumes.put((UUID) row[0], toBigDecimal(row[1]));
        }
        return volumes;
    }

    // --- Helpers ---

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal bd) return bd;
        return new BigDecimal(value.toString());
    }

    private static long toLong(Object value) {
        if (value == null) return 0L;
        return ((Number) value).longValue();
    }

    private static OffsetDateTime toOffsetDateTime(Object value) {
        if (value == null) return null;
        if (value instanceof OffsetDateTime odt) return odt;
        if (value instanceof Timestamp ts) return ts.toInstant().atOffset(ZoneOffset.UTC);
        return null;
    }
}
