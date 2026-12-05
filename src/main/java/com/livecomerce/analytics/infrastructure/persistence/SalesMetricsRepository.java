package com.livecomerce.analytics.infrastructure.persistence;

import com.livecomerce.analytics.domain.OrderSalesEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface SalesMetricsRepository extends JpaRepository<OrderSalesEntity, UUID> {

    /**
     * Store-channel sales per store. LIVE orders also persist the seller's {@code store_id}, so
     * {@code sales_channel} must filter them out or live sales would rank as store sales.
     */
    @Query(value = """
            SELECT o.store_id AS storeId, COALESCE(SUM(oi.subtotal), 0) AS volume
            FROM orders o
            JOIN order_items oi ON oi.order_id = o.id AND oi.status = 'PAID'
            WHERE o.store_id IN :storeIds
              AND o.sales_channel = 'STORE'
              AND o.created_at >= :from AND o.created_at < :to
            GROUP BY o.store_id
            """, nativeQuery = true)
    List<Object[]> findRecentSalesVolumeByStores(@Param("storeIds") Collection<UUID> storeIds,
                                                  @Param("from") OffsetDateTime from,
                                                  @Param("to") OffsetDateTime to);

    /**
     * Order counts come from {@code orders.status} over every order of the seller in the range: a
     * CANCELLED order never has PAID items, so counting from paid items would never see it.
     * Revenue and paid orders follow {@link com.livecomerce.shared.SaleDefinition}, carried by the
     * {@code soldStatuses}, {@code soldItemStatus} and {@code nonSaleItemType} parameters.
     */
    @Query(value = """
            SELECT (SELECT COALESCE(SUM(oi.subtotal), 0)
                    FROM orders ro
                    JOIN order_items oi ON oi.order_id = ro.id
                    WHERE ro.seller_id = :sellerId
                      AND ro.created_at >= :from AND ro.created_at < :to
                      AND ro.status IN (:soldStatuses)
                      AND oi.status = :soldItemStatus
                      AND oi.item_type <> :nonSaleItemType) AS total_revenue,
                   COUNT(*) AS total_orders,
                   COUNT(*) FILTER (WHERE o.status IN (:soldStatuses)) AS paid_orders,
                   COUNT(*) FILTER (WHERE o.status = 'CANCELLED') AS cancelled_orders
            FROM orders o
            WHERE o.seller_id = :sellerId
              AND o.created_at >= :from AND o.created_at < :to
            """, nativeQuery = true)
    List<Object[]> findSalesSummary(@Param("sellerId") UUID sellerId,
                              @Param("from") OffsetDateTime from,
                              @Param("to") OffsetDateTime to,
                              @Param("soldStatuses") Collection<String> soldStatuses,
                              @Param("soldItemStatus") String soldItemStatus,
                              @Param("nonSaleItemType") String nonSaleItemType);

    @Query(value = """
            SELECT COUNT(*) FROM order_items oi
            JOIN orders o ON o.id = oi.order_id
            WHERE o.seller_id = :sellerId
              AND o.created_at >= :from AND o.created_at < :to
            """, nativeQuery = true)
    long countTotalItems(@Param("sellerId") UUID sellerId,
                         @Param("from") OffsetDateTime from,
                         @Param("to") OffsetDateTime to);

    @Query(value = """
            SELECT COUNT(*) FROM order_items oi
            JOIN orders o ON o.id = oi.order_id
            WHERE o.seller_id = :sellerId AND oi.status = 'PAID'
              AND o.created_at >= :from AND o.created_at < :to
            """, nativeQuery = true)
    long countPaidItems(@Param("sellerId") UUID sellerId,
                        @Param("from") OffsetDateTime from,
                        @Param("to") OffsetDateTime to);

    /** Sales of {@link com.livecomerce.shared.SaleDefinition} bucketed by item payment time. */
    @Query(value = """
            SELECT date_trunc(:period, oi.paid_at) AS period_bucket,
                   COALESCE(SUM(oi.subtotal), 0) AS revenue,
                   COUNT(DISTINCT o.id) AS order_count
            FROM order_items oi
            JOIN orders o ON o.id = oi.order_id
            WHERE o.seller_id = :sellerId
              AND o.status IN (:soldStatuses)
              AND oi.status = :soldItemStatus
              AND oi.item_type <> :nonSaleItemType
              AND oi.paid_at >= :from AND oi.paid_at < :to
            GROUP BY period_bucket
            ORDER BY period_bucket
            """, nativeQuery = true)
    List<Object[]> findRevenueByPeriod(@Param("sellerId") UUID sellerId,
                                       @Param("period") String period,
                                       @Param("from") OffsetDateTime from,
                                       @Param("to") OffsetDateTime to,
                                       @Param("soldStatuses") Collection<String> soldStatuses,
                                       @Param("soldItemStatus") String soldItemStatus,
                                       @Param("nonSaleItemType") String nonSaleItemType);

    @Query(value = """
            SELECT p.method, COUNT(*) AS cnt, COALESCE(SUM(p.amount), 0) AS total
            FROM payments p
            JOIN orders o ON o.id = p.order_id
            WHERE o.seller_id = :sellerId AND p.status = 'CONFIRMED'
              AND p.confirmed_at >= :from AND p.confirmed_at < :to
            GROUP BY p.method
            """, nativeQuery = true)
    List<Object[]> findPaymentMethodBreakdown(@Param("sellerId") UUID sellerId,
                                               @Param("from") OffsetDateTime from,
                                               @Param("to") OffsetDateTime to);

    /**
     * Commission frozen on each order when it became PAID (V64), for the seller's orders paid in
     * [from, to). Orders paid before the commission engine have {@code commission_amount} NULL
     * and count as 0: their rate cannot be reconstructed.
     */
    @Query(value = """
            SELECT COALESCE(SUM(COALESCE(o.commission_amount, 0)), 0)
            FROM orders o
            WHERE o.seller_id = :sellerId
              AND o.paid_at >= :from AND o.paid_at < :to
            """, nativeQuery = true)
    Object findCommission(@Param("sellerId") UUID sellerId,
                          @Param("from") OffsetDateTime from,
                          @Param("to") OffsetDateTime to);
}
