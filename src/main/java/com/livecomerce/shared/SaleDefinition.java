package com.livecomerce.shared;

import java.util.List;

/**
 * The single definition of "a sale", shared by the commission GMV (order module) and the seller
 * analytics (analytics module), so both report the same amount for the same orders.
 *
 * <p>A sale is the {@link #SOLD_ITEM_STATUS} items of an order whose status is one of
 * {@link #SOLD_ORDER_STATUSES}, excluding {@link #NON_SALE_ITEM_TYPE} items: products only, never
 * shipping. OPEN orders (even with items already paid) and CANCELLED orders are not sales.
 *
 * <p>Values are the persisted codes of {@code orders.status}, {@code order_items.status} and
 * {@code order_items.item_type}: the order module maps them to its enums and the analytics module
 * binds them as native-query parameters, so neither duplicates the rule.
 */
public final class SaleDefinition {

    /** Order statuses whose orders count as sold. */
    public static final List<String> SOLD_ORDER_STATUSES = List.of("PAID", "SHIPPED", "DELIVERED");

    /** Item status a sold item has. */
    public static final String SOLD_ITEM_STATUS = "PAID";

    /** Item type that is never part of a sale (nor of the commission base). */
    public static final String NON_SALE_ITEM_TYPE = "SHIPPING";

    private SaleDefinition() {
    }
}
