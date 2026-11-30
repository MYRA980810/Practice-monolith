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
import java.util.function.Predicate;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order implements Persistable<UUID> {

    private static final BigDecimal NO_SERVICE_FEE = BigDecimal.ZERO.setScale(2);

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

    /**
     * Flat service fee the buyer pays on top of the products (MXN), set from the
     * {@link BuyerServiceFeePolicy} when the order is opened and never changed afterwards: it is
     * disclosed in the checkout response before the buyer pays, so the total shown then must not
     * move. Always 0 for {@link SalesChannel#LIVE}. Not part of GMV nor of the commission base.
     */
    @Column(name = "buyer_service_fee", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal buyerServiceFee;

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
        return open(buyerId, sellerId, SalesChannel.LIVE, sellerStoreId, liveSessionId, currency, NO_SERVICE_FEE);
    }

    /**
     * Opens an order bought from a store. A STORE order never belongs to a live: live purchases
     * are LIVE orders ({@link #openForLive}).
     *
     * @param sellerId  the store owner (required)
     * @param storeId   the store (required)
     * @param feePolicy the buyer service fee in force; its STORE fee is frozen on the order now
     */
    public static Order openForStore(UUID buyerId, UUID sellerId, UUID storeId, String currency,
                                     BuyerServiceFeePolicy feePolicy) {
        Objects.requireNonNull(storeId, "storeId is required for a STORE order");
        Objects.requireNonNull(feePolicy, "feePolicy is required for a STORE order");
        return open(buyerId, sellerId, SalesChannel.STORE, storeId, null, currency,
                feePolicy.feeFor(SalesChannel.STORE));
    }

    private static Order open(UUID buyerId, UUID sellerId, SalesChannel salesChannel, UUID storeId,
                              UUID liveSessionId, String currency, BigDecimal buyerServiceFee) {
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
        order.buyerServiceFee = buyerServiceFee;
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
     * What the buyer pays (or is asked to pay) for this order, always
     * {@link #productsSubtotal()} + {@link #shippingTotal()} + {@link #effectiveServiceFee()}:
     * every item still in it (RESERVED or PAID, shipping included; EXPIRED items are gone) plus
     * the service fee actually charged. Once nothing is left to pay (every item expired) the
     * total is 0: the fee is never charged alone.
     */
    public BigDecimal total() {
        return productsSubtotal()
                .add(shippingTotal())
                .add(effectiveServiceFee())
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The products still in the order: every non-EXPIRED item that is not
     * {@link OrderItemType#SHIPPING} (RESERVED or PAID). Unlike {@link #paidSubtotal()} it does
     * not wait for payment: it is what the buyer is shown under "Productos".
     */
    public BigDecimal productsSubtotal() {
        return billableSubtotal(item -> item.getItemType() != OrderItemType.SHIPPING);
    }

    /** The shipping still in the order: every non-EXPIRED {@link OrderItemType#SHIPPING} item. */
    public BigDecimal shippingTotal() {
        return billableSubtotal(item -> item.getItemType() == OrderItemType.SHIPPING);
    }

    /**
     * The service fee the buyer is actually charged, as opposed to the {@link #buyerServiceFee}
     * frozen when the order was opened (which is never changed). It is 0 when the order is
     * {@link OrderStatus#CANCELLED} (nothing was bought) or when nothing is left to pay (every
     * item expired, or no item yet): the fee is never charged alone.
     */
    public BigDecimal effectiveServiceFee() {
        if (status == OrderStatus.CANCELLED || !hasBillableItems()) {
            return NO_SERVICE_FEE;
        }
        return buyerServiceFee.setScale(2, RoundingMode.HALF_UP);
    }

    private boolean hasBillableItems() {
        return items.stream().anyMatch(i -> i.getStatus() != OrderItemStatus.EXPIRED);
    }

    private BigDecimal billableSubtotal(Predicate<OrderItem> filter) {
        return items.stream()
                .filter(i -> i.getStatus() != OrderItemStatus.EXPIRED)
                .filter(filter)
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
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
