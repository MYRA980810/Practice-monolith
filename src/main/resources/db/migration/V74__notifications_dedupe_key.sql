-- Idempotency key for notifications created by retried event listeners (e.g. the seller's
-- order-confirmed notification, keyed "order-confirmed:<orderId>"): a resubmitted publication
-- inserts with ON CONFLICT DO NOTHING instead of creating a duplicate. NULL for every
-- notification that needs no deduplication, so existing rows and writers are unaffected.
ALTER TABLE notifications ADD COLUMN dedupe_key VARCHAR(120);

CREATE UNIQUE INDEX uq_notifications_dedupe_key ON notifications(dedupe_key) WHERE dedupe_key IS NOT NULL;
