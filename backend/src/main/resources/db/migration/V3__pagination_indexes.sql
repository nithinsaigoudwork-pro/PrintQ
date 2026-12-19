-- Additive indexes for shop-scoped date sorting/filtering without modifying existing data
CREATE INDEX IF NOT EXISTS idx_orders_shop_created ON print_orders(shop_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_shop_created ON payments(shop_id, created_at DESC);
