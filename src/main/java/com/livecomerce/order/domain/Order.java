package com.livecomerce.order.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "buyer_id", nullable = false)
    private UUID buyerId;

    /**
     * The store the order is attributed to. Always set for {@link SalesChannel#STORE}; for
     * {@link SalesChannel#LIVE} it is the seller's store when one exists (legacy attribution
     * kept for readers still keyed on {@code store_id}), else null. The seller is
     * {@link #sellerId}, never derived from this column.
     */
    @Column(name = "store_id")
    private UUID storeId;

    /** Who sold the order; resolved server-side when the order is opened, never from the client. */
    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sales_channel", nullable = false, updatable = false, length = 10)
    private SalesChannel salesChannel;

    @Column(name = "live_id")
    private UUID liveSessionId;

    @Column(nullable = false, length = 15)
    private OrderStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "shipping_address_snapshot", columnDefinition = "jsonb")
    private String shippingAddress;

    @Column(name = "tracking_number", length = 100)
    private String trackingNumber;

    /** When the order became {@link OrderStatus#PAID}; null while OPEN and for CANCELLED orders. */
    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    /**
     * Commission rate the seller pays on this order (fraction, e.g. 0.08), frozen when the order
     * becomes PAID and never recomputed. Null until then.
     */
    @Column(name = "commission_rate", precision = 5, scale = 4)
    private BigDecimal commissionRate;

    /** {@link #paidSubtotal()} × {@link #commissionRate}, HALF_UP to the cent. Null until PAID. */
    @Column(name = "commission_amount", precision = 12, scale = 2)
    private BigDecimal commissionAmount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @Transient
    private boolean isNew = false;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    /**
     * Opens an order bought during a live.
     *
     * @param sellerId      the live's seller (required)
     * @param liveSessionId the live (required)
     * @param sellerStoreId the seller's store, if any — legacy {@code store_id} attribution
     */
    public static Order openForLive(UUID buyerId, UUID sellerId, UUID liveSessionId, UUID sellerStoreId,
                                    String currency) {
        Objects.requireNonNull(liveSessionId, "liveSessionId is required for a LIVE order");
        return open(buyerId, sellerId, SalesChannel.LIVE, sellerStoreId, liveSessionId, currency);
    }

    /**
     * Opens an order bought from a store. A STORE order never belongs to a live: live purchases
     * are LIVE orders ({@link #openForLive}).
     *
     * @param sellerId the store owner (required)
     * @param storeId  the store (required)
     */
    public static Order openForStore(UUID buyerId, UUID sellerId, UUID storeId, String currency) {
        Objects.requireNonNull(storeId, "storeId is required for a STORE order");
        return open(buyerId, sellerId, SalesChannel.STORE, storeId, null, currency);
    }

    private static Order open(UUID buyerId, UUID sellerId, SalesChannel salesChannel, UUID storeId,
                              UUID liveSessionId, String currency) {
        var order = new Order();
        order.id            = UUID.randomUUID();
        order.isNew         = true;
        order.buyerId       = buyerId;
        order.sellerId      = Objects.requireNonNull(sellerId, "sellerId is required");
        order.salesChannel  = salesChannel;
        order.storeId       = storeId;
        order.liveSessionId = liveSessionId;
        order.status        = OrderStatus.OPEN;
        order.currency      = currency != null ? currency : "MXN";
        order.createdAt     = OffsetDateTime.now();
        order.updatedAt     = OffsetDateTime.now();
        return order;
    }

    public OrderItem addItem(UUID productId, UUID variantId, String productName,
                             BigDecimal unitPrice, String currency,
                             int qty, int ttlMinutes, OrderItemType itemType) {
        var item = OrderItem.reserve(this, productId, variantId, productName, unitPrice, currency, qty, ttlMinutes, itemType);
        this.items.add(item);
        this.updatedAt = OffsetDateTime.now();
        return item;
    }

    public void confirmItemPayment(UUID itemId) {
        var item = findItem(itemId);
        item.confirmPayment();
        this.updatedAt = OffsetDateTime.now();
    }

    public List<OrderItem> expireReservedItems(OffsetDateTime now) {
        var expired = items.stream()
                .filter(i -> i.isExpiredAt(now))
                .toList();
        expired.forEach(OrderItem::expire);
        this.updatedAt = OffsetDateTime.now();
        return expired;
    }

    public List<OrderItem> finalizeWith(String shippingAddress) {
        var expired = expireReservedItems(OffsetDateTime.now());
        boolean hasPaidItems = items.stream()
                .anyMatch(i -> i.getStatus() == OrderItemStatus.PAID);
        var now = OffsetDateTime.now();
        this.status           = hasPaidItems ? OrderStatus.PAID : OrderStatus.CANCELLED;
        this.paidAt           = hasPaidItems ? now : null;
        this.shippingAddress  = shippingAddress;
        this.updatedAt        = now;
        return expired;
    }

    /**
     * The products the buyer actually paid for: the sum of PAID product items' subtotals.
     * {@link OrderItemType#SHIPPING} items never count (neither for GMV nor for commission).
     */
    public BigDecimal paidSubtotal() {
        return items.stream()
                .filter(i -> i.getStatus() == OrderItemStatus.PAID)
                .filter(i -> i.getItemType() != OrderItemType.SHIPPING)
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Freezes the commission on a paid order: stores {@code rate} and {@code paidSubtotal × rate}
     * rounded HALF_UP to the cent. Frozen once: if a commission is already set this is a no-op, so
     * a replayed or duplicated transition never reprices the order.
     *
     * @return {@code true} if the commission was frozen now, {@code false} if it already was
     * @throws IllegalStateException if the order has never been paid (OPEN or CANCELLED)
     */
    public boolean freezeCommission(BigDecimal rate) {
        Objects.requireNonNull(rate, "rate is required");
        if (this.commissionRate != null) {
            return false;
        }
        if (this.status == OrderStatus.OPEN || this.status == OrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot freeze the commission of an order with status: " + this.status);
        }
        this.commissionRate   = rate;
        this.commissionAmount = paidSubtotal().multiply(rate).setScale(2, RoundingMode.HALF_UP);
        this.updatedAt        = OffsetDateTime.now();
        return true;
    }

    public void markShipped(String trackingNumber) {
        if (this.status != OrderStatus.PAID) {
            throw new IllegalStateException("Cannot ship an order with status: " + this.status);
        }
        this.status         = OrderStatus.SHIPPED;
        this.trackingNumber = trackingNumber;
        this.updatedAt      = OffsetDateTime.now();
    }

    public void markDelivered() {
        if (this.status != OrderStatus.SHIPPED) {
            throw new IllegalStateException("Cannot deliver an order with status: " + this.status);
        }
        this.status    = OrderStatus.DELIVERED;
        this.updatedAt = OffsetDateTime.now();
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    private OrderItem findItem(UUID itemId) {
        return items.stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
    }
}
