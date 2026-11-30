-- Module: order
-- Paginated order lists, newest first (createdAt DESC, id DESC):
--   GET /api/seller/orders : WHERE seller_id = ? [AND sales_channel/status/created_at filters]
--   GET /api/buyer/orders  : WHERE buyer_id  = ? [AND status filter]
-- Without these, Postgres reads every order of the party through idx_orders_seller_id /
-- idx_orders_buyer_id and sorts them for each page.

CREATE INDEX idx_orders_seller_created_at
    ON orders (seller_id, created_at DESC, id DESC);

CREATE INDEX idx_orders_buyer_created_at
    ON orders (buyer_id, created_at DESC, id DESC);
