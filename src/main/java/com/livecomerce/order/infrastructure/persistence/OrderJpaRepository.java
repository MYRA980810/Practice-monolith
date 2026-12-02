package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemStatus;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface OrderJpaRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id = :id")
    Optional<Order> findByIdWithItems(@Param("id") UUID id);

    /**
     * Loads a page's orders with their items in one query (second step of a paginated list: the
     * page itself is selected without the collection fetch, so paging stays in SQL). The result
     * order is unspecified: callers re-apply the page order.
     */
    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id IN :ids")
    List<Order> findAllWithItemsByIdIn(@Param("ids") Collection<UUID> ids);

    /** Rows of {@code [id, salesChannel, liveSessionId]}; no entity (nor its items) is loaded. */
    @Query("SELECT o.id, o.salesChannel, o.liveSessionId FROM Order o WHERE o.id IN :ids")
    List<Object[]> findSaleOriginsByIdIn(@Param("ids") Collection<UUID> ids);

    /**
     * Live-scoped lookup: {@code liveSessionId} MUST NOT be {@code null}.
     * The {@code = :liveSessionId} comparison relies on SQL equality
     * semantics, which never match {@code NULL} (a null-safe {@code IS NOT
     * DISTINCT FROM} would be needed for that). Its only real caller is
     * {@code PlaceOrderItemService}, which always passes a non-null
     * {@code liveSessionId} on the live-purchase path — STORE purchases
     * ({@code PlaceOrderItemService}'s store path and {@code
     * PlaceCartOrderService}) never call this query at all, since they
     * always open a fresh Order rather than reusing one. Left unchanged deliberately: "fixing" the
     * null comparison here would be dead code for this query's only caller
     * and an unnecessary risk to the live-purchase path.
     */
    @Query("""
            SELECT o FROM Order o LEFT JOIN FETCH o.items
            WHERE o.buyerId = :buyerId
              AND o.liveSessionId = :liveSessionId
              AND o.status = :status
            """)
    Optional<Order> findActiveByBuyerAndLive(
            @Param("buyerId") UUID buyerId,
            @Param("liveSessionId") UUID liveSessionId,
            @Param("status") OrderStatus status);

    @Query("""
            SELECT o FROM Order o LEFT JOIN FETCH o.items
            WHERE o.sellerId = :sellerId
              AND o.liveSessionId = :liveId
              AND o.status = :status
            """)
    List<Order> findReadyToShipByLive(
            @Param("sellerId") UUID sellerId,
            @Param("liveId") UUID liveId,
            @Param("status") OrderStatus status);

    @Query("""
            SELECT DISTINCT o FROM Order o JOIN FETCH o.items i
            WHERE i.status = :itemStatus
              AND i.reservedUntil < CURRENT_TIMESTAMP
            """)
    List<Order> findOrdersWithExpiredReservations(@Param("itemStatus") OrderItemStatus itemStatus);

    /** Paid GMV of a seller in one channel since a moment; {@code null} when there are no sales. */
    @Query("""
            SELECT SUM(i.subtotal) FROM OrderItem i JOIN i.order o
            WHERE o.sellerId = :sellerId
              AND o.salesChannel = :channel
              AND o.status IN :statuses
              AND o.paidAt >= :since
              AND i.status = :itemStatus
              AND i.itemType <> :excludedItemType
            """)
    BigDecimal sumPaidGmv(
            @Param("sellerId") UUID sellerId,
            @Param("channel") SalesChannel channel,
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("since") OffsetDateTime since,
            @Param("itemStatus") OrderItemStatus itemStatus,
            @Param("excludedItemType") OrderItemType excludedItemType);

    /** {@link #sumPaidGmv} leaving one order out (the one being paid). */
    @Query("""
            SELECT SUM(i.subtotal) FROM OrderItem i JOIN i.order o
            WHERE o.sellerId = :sellerId
              AND o.salesChannel = :channel
              AND o.status IN :statuses
              AND o.paidAt >= :since
              AND i.status = :itemStatus
              AND i.itemType <> :excludedItemType
              AND o.id <> :excludedOrderId
            """)
    BigDecimal sumPaidGmvExcluding(
            @Param("sellerId") UUID sellerId,
            @Param("channel") SalesChannel channel,
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("since") OffsetDateTime since,
            @Param("itemStatus") OrderItemStatus itemStatus,
            @Param("excludedItemType") OrderItemType excludedItemType,
            @Param("excludedOrderId") UUID excludedOrderId);
}
