-- Track exact receipt & refund timestamps for accurate Asia/Kolkata sales reporting

ALTER TABLE print_orders
    ADD COLUMN paid_at TIMESTAMPTZ,
    ADD COLUMN refunded_paise INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN refunded_at TIMESTAMPTZ;

-- Backfill any existing paid orders
UPDATE print_orders
SET paid_at = updated_at
WHERE payment_status IN ('PAID', 'REFUND_PENDING', 'REFUNDED', 'REFUND_FAILED')
  AND paid_at IS NULL;

CREATE INDEX idx_orders_shop_paid_at ON print_orders(shop_id, paid_at) WHERE paid_at IS NOT NULL;
CREATE INDEX idx_orders_shop_refunded_at ON print_orders(shop_id, refunded_at) WHERE refunded_at IS NOT NULL;
