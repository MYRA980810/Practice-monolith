-- Module: order
-- Orders carry their seller and the channel they were sold on, so seller-scoped features
-- (order access, commission, reviews) stop deriving the seller from store_id.
--
--   seller_id     : LIVE  -> lives.seller_id of the order's live
--                   STORE -> stores.user_id of the order's store
--   sales_channel : LIVE if the order came from a live (live_id set), else STORE
--
-- store_id is left untouched: live orders keep their legacy store attribution, which is what
-- analytics, reviews and seller order access still read.

ALTER TABLE orders
    ADD COLUMN seller_id     UUID REFERENCES users(id),
    ADD COLUMN sales_channel VARCHAR(10);

UPDATE orders o
SET sales_channel = 'LIVE',
    seller_id     = l.seller_id
FROM lives l
WHERE o.live_id = l.id;

UPDATE orders o
SET sales_channel = 'STORE',
    seller_id     = s.user_id
FROM stores s
WHERE o.live_id IS NULL
  AND o.store_id = s.id;

-- Every order has either a live (lives.seller_id is NOT NULL) or a store (stores.user_id is
-- NOT NULL), so nothing should be left. If something is, fail loudly instead of guessing or
-- deleting order history: the row has to be fixed by hand before this migration can run.
DO $$
DECLARE
    orphans INTEGER;
BEGIN
    SELECT COUNT(*) INTO orphans FROM orders WHERE seller_id IS NULL OR sales_channel IS NULL;
    IF orphans > 0 THEN
        RAISE EXCEPTION 'V63: % order(s) have neither a live nor a store to resolve their seller from', orphans;
    END IF;
END $$;

ALTER TABLE orders
    ALTER COLUMN seller_id     SET NOT NULL,
    ALTER COLUMN sales_channel SET NOT NULL,
    ADD CONSTRAINT chk_orders_sales_channel CHECK (sales_channel IN ('LIVE', 'STORE')),
    ADD CONSTRAINT chk_orders_store_channel_has_store CHECK (sales_channel <> 'STORE' OR store_id IS NOT NULL);

CREATE INDEX idx_orders_seller_id ON orders(seller_id);
