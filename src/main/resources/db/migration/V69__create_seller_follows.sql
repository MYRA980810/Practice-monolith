-- Module: seller
-- A buyer follows the seller account, not the store. store_followers stays in place (no longer
-- written) until a later cleanup migration drops it.

CREATE TABLE seller_follows (
    follower_id UUID        NOT NULL REFERENCES users(id),
    seller_id   UUID        NOT NULL REFERENCES users(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (follower_id, seller_id),
    CONSTRAINT chk_seller_follows_not_self CHECK (follower_id <> seller_id)
);

-- Followers of a seller (count, newest-first list, live-started recipients). The primary key
-- already serves the follower side (the buyer's followed sellers, follow/unfollow, status).
CREATE INDEX idx_seller_follows_seller_created_at
    ON seller_follows (seller_id, created_at DESC, follower_id DESC);

-- Backfill: following a store becomes following its owner. A user who owned the store they
-- followed is skipped; the earliest follow time is kept.
--
-- DEPLOY WINDOW: during a rolling deploy, instances still running the previous release keep
-- writing new follows to store_followers after this migration ran; those rows are not copied
-- here and there is deliberately no runtime dual-write. The later cleanup migration that drops
-- store_followers MUST FIRST re-run the block below verbatim (it is idempotent: existing pairs
-- are left untouched), and only then DROP TABLE store_followers. V69MigrationBackfillTest
-- re-runs this exact block, so keep the markers.
-- BEGIN reusable backfill
INSERT INTO seller_follows (follower_id, seller_id, created_at)
SELECT sf.user_id, s.user_id, MIN(sf.created_at)
FROM store_followers sf
JOIN stores s ON s.id = sf.store_id
WHERE sf.user_id <> s.user_id
GROUP BY sf.user_id, s.user_id
ON CONFLICT DO NOTHING;
-- END reusable backfill
