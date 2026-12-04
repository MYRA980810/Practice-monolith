package com.livecomerce.analytics.infrastructure.persistence;

import com.livecomerce.analytics.domain.OrderSalesEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface ChannelMetricsRepository extends JpaRepository<OrderSalesEntity, UUID> {

    /** Sales of {@link com.livecomerce.shared.SaleDefinition} split by channel. */
    @Query(value = """
            SELECT COALESCE(SUM(CASE WHEN o.live_id IS NULL THEN oi.subtotal ELSE 0 END), 0) AS store_revenue,
                   COUNT(DISTINCT CASE WHEN o.live_id IS NULL THEN o.id END) AS store_orders,
                   COALESCE(SUM(CASE WHEN o.live_id IS NOT NULL THEN oi.subtotal ELSE 0 END), 0) AS live_revenue,
                   COUNT(DISTINCT CASE WHEN o.live_id IS NOT NULL THEN o.id END) AS live_orders
            FROM orders o
            JOIN order_items oi ON oi.order_id = o.id
                AND oi.status = :soldItemStatus
                AND oi.item_type <> :nonSaleItemType
            WHERE o.seller_id = :sellerId
              AND o.status IN (:soldStatuses)
              AND o.created_at >= :from AND o.created_at < :to
            """, nativeQuery = true)
    List<Object[]> findChannelComparison(@Param("sellerId") UUID sellerId,
                                    @Param("from") OffsetDateTime from,
                                    @Param("to") OffsetDateTime to,
                                    @Param("soldStatuses") Collection<String> soldStatuses,
                                    @Param("soldItemStatus") String soldItemStatus,
                                    @Param("nonSaleItemType") String nonSaleItemType);

    @Query(value = """
            WITH order_agg AS (
                SELECT o.live_id AS live_id,
                       COALESCE(SUM(oi.subtotal), 0) AS revenue,
                       COALESCE(SUM(oi.quantity), 0) AS units_sold
                FROM orders o
                JOIN order_items oi ON oi.order_id = o.id AND oi.status = 'PAID'
                WHERE o.seller_id = :sellerId
                GROUP BY o.live_id
            ),
            product_agg AS (
                SELECT lp.live_id AS live_id,
                       COALESCE(SUM(lp.stock_allocated), 0) AS total_allocated
                FROM live_products lp
                GROUP BY lp.live_id
            )
            SELECT l.id, l.title,
                   COALESCE(oa.revenue, 0)         AS revenue,
                   COALESCE(oa.units_sold, 0)      AS units_sold,
                   l.peak_viewers,
                   COALESCE(pa.total_allocated, 0) AS total_allocated
            FROM lives l
            LEFT JOIN order_agg   oa ON oa.live_id = l.id
            LEFT JOIN product_agg pa ON pa.live_id = l.id
            WHERE l.seller_id = :sellerId
              AND l.status = 'ENDED'
              AND l.ended_at >= :from AND l.ended_at < :to
            ORDER BY revenue DESC
            """, nativeQuery = true)
    List<Object[]> findLivePerformances(@Param("sellerId") UUID sellerId,
                                         @Param("from") OffsetDateTime from,
                                         @Param("to") OffsetDateTime to);
}
