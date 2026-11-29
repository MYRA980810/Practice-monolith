-- Module: store (billing removed)
-- Subscriptions are gone: sellers pay a continuous commission frozen on each order (V64), so
-- the billing module, the store plan and the per-store commission rate are dropped.
--
-- subscriptions : created twice in history. V2 created it keyed by store_id (plan, price_amount,
--                 starts_at/ends_at); V9 created it again keyed by user_id (gateway, external_id,
--                 current_period_*), which is the shape every existing database has. Both
--                 shapes end here, so IF EXISTS keeps this migration valid for either lineage.
--                 V9 was edited to CREATE TABLE IF NOT EXISTS so fresh databases can migrate;
--                 databases that applied the old V9 need a one-off `flyway repair`.
-- stores.plan, stores.commission_rate : the plan (and its CHECK constraint) and the commission
--                 rate it set. The commission now lives on orders.commission_rate/_amount.

DROP TABLE IF EXISTS subscriptions;

ALTER TABLE stores
    DROP COLUMN IF EXISTS plan,
    DROP COLUMN IF EXISTS commission_rate;
