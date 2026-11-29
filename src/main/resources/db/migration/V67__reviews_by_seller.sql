-- Module: review
-- Reviews belong to the seller, not to the store: a seller has 0..1 store and one rating
-- shared by every channel it sells on (lives and its optional store). The store only shows
-- its owner's reputation.
--
--   seller_id : orders.seller_id of the reviewed order (one review per order, order_id is the PK)
--   store_id  : kept as informational attribution only; nullable, because a store-less seller's
--               live orders have no store (the old NOT NULL made those orders unreviewable)
--
-- product_ratings (keyed by review/order item/product) and store_ranking_snapshots (store
-- ranking output, recomputed by the ranking job from the owner's seller rating) need no change.

ALTER TABLE reviews
    ADD COLUMN seller_id UUID REFERENCES users(id);

UPDATE reviews r
SET seller_id = o.seller_id
FROM orders o
WHERE o.id = r.order_id;

-- order_id is a NOT NULL FK to orders and orders.seller_id is NOT NULL since V63, so every
-- review resolves. Fail loudly instead of guessing if one does not.
DO $$
DECLARE
    orphans INTEGER;
BEGIN
    SELECT COUNT(*) INTO orphans FROM reviews WHERE seller_id IS NULL;
    IF orphans > 0 THEN
        RAISE EXCEPTION 'V67: % review(s) could not resolve their seller from the reviewed order', orphans;
    END IF;
END $$;

ALTER TABLE reviews
    ALTER COLUMN seller_id SET NOT NULL,
    ALTER COLUMN store_id  DROP NOT NULL;

-- Serves the seller's paged review list (newest first) and the per-seller rating aggregate.
CREATE INDEX idx_reviews_seller_created_at ON reviews(seller_id, created_at DESC);

-- Nothing reads reviews by store_id anymore.
DROP INDEX IF EXISTS idx_reviews_store_id;
