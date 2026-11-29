-- Module: order
-- Continuous seller commission, frozen on the order when it becomes PAID.
--
--   paid_at           : when the order became PAID. The tier GMV window (last 90 days) is measured
--                       on it; orders only had per-item paid_at before, and updated_at moves on
--                       every later change (ship, deliver), so it cannot date the sale.
--   commission_rate   : rate frozen at PAID (fraction, e.g. 0.0800). Null until PAID.
--   commission_amount : paid products subtotal x rate, HALF_UP to the cent (MXN). Null until PAID.
--
-- Backfill:
--   paid_at           : for orders already PAID/SHIPPED/DELIVERED, the latest paid_at of their PAID
--                       items (falling back to updated_at), so existing sales count toward the GMV.
--   commission_*      : left NULL. The app is not in production and the rate those orders would
--                       have had cannot be reconstructed faithfully; only orders paid from now on
--                       carry a commission.

ALTER TABLE orders
    ADD COLUMN paid_at           TIMESTAMPTZ,
    ADD COLUMN commission_rate   NUMERIC(5, 4),
    ADD COLUMN commission_amount NUMERIC(12, 2),
    ADD CONSTRAINT chk_orders_commission_rate
        CHECK (commission_rate IS NULL OR (commission_rate > 0 AND commission_rate < 1)),
    ADD CONSTRAINT chk_orders_commission_rate_and_amount
        CHECK ((commission_rate IS NULL) = (commission_amount IS NULL));

UPDATE orders o
SET paid_at = COALESCE(
        (SELECT MAX(oi.paid_at) FROM order_items oi WHERE oi.order_id = o.id AND oi.status = 'PAID'),
        o.updated_at)
WHERE o.status IN ('PAID', 'SHIPPED', 'DELIVERED');

-- 90-day GMV per seller and channel: WHERE seller_id = ? AND sales_channel = ? AND paid_at >= ?
CREATE INDEX idx_orders_seller_channel_paid_at
    ON orders (seller_id, sales_channel, paid_at)
    WHERE paid_at IS NOT NULL;
