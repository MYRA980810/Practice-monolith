-- Module: order
-- Flat service fee the buyer pays per STORE order (default 2.00 MXN, order.service-fee.store).
--
--   buyer_service_fee : set when the order is opened and never changed (it is disclosed in the
--                       checkout response, before the buyer pays). Always 0 for LIVE orders.
--                       Order total = items still in the order + buyer_service_fee. It is NOT
--                       part of the seller's GMV nor of the commission base (both sum
--                       order_items.subtotal only).
--
-- Backfill: existing rows get 0 through the column DEFAULT. The app is not in production and
-- those orders were placed (and their totals shown) without a fee, so charging it retroactively
-- would change totals buyers already saw.

ALTER TABLE orders
    ADD COLUMN buyer_service_fee NUMERIC(12, 2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_orders_buyer_service_fee_non_negative CHECK (buyer_service_fee >= 0);
