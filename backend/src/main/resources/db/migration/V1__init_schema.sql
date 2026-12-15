-- PrintQ Initial PostgreSQL Schema

CREATE TABLE shops (
    id UUID PRIMARY KEY,
    owner_email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(80) NOT NULL UNIQUE,
    is_open BOOLEAN NOT NULL DEFAULT TRUE,
    daily_token_seq INTEGER NOT NULL DEFAULT 0,
    token_seq_date DATE NOT NULL DEFAULT CURRENT_DATE,
    razorpay_key_id VARCHAR(120),
    razorpay_key_secret_enc TEXT,
    razorpay_webhook_secret_enc TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE shop_pricing (
    shop_id UUID PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    bw_single_paise INTEGER NOT NULL DEFAULT 200,
    bw_double_paise INTEGER NOT NULL DEFAULT 300,
    color_single_paise INTEGER NOT NULL DEFAULT 1000,
    color_double_paise INTEGER NOT NULL DEFAULT 1800,
    a3_multiplier_bps INTEGER NOT NULL DEFAULT 20000,
    aadhaar_2up_paise INTEGER NOT NULL DEFAULT 1000,
    passport_grid_paise INTEGER NOT NULL DEFAULT 3000,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE print_orders (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
    token_number VARCHAR(20) NOT NULL,
    guest_token VARCHAR(64) NOT NULL UNIQUE,
    idempotency_key VARCHAR(128) NOT NULL,
    customer_name VARCHAR(100),
    status VARCHAR(32) NOT NULL,
    cancel_reason VARCHAR(500),
    payment_method VARCHAR(32) NOT NULL,
    payment_status VARCHAR(32) NOT NULL,
    total_paise INTEGER NOT NULL,
    files_deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_orders_shop_idempotency UNIQUE (shop_id, idempotency_key)
);

CREATE TABLE order_files (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES print_orders(id) ON DELETE CASCADE,
    s3_key VARCHAR(512),
    composite_s3_key VARCHAR(512),
    original_filename VARCHAR(255) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    total_pages INTEGER NOT NULL,
    mode VARCHAR(32) NOT NULL,
    copies INTEGER NOT NULL,
    color_mode VARCHAR(16) NOT NULL,
    sided VARCHAR(16) NOT NULL,
    paper_size VARCHAR(16) NOT NULL,
    orientation VARCHAR(16) NOT NULL,
    page_range VARCHAR(120) NOT NULL,
    billable_pages INTEGER NOT NULL,
    line_total_paise INTEGER NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES print_orders(id) ON DELETE CASCADE,
    shop_id UUID NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
    razorpay_order_id VARCHAR(100) NOT NULL UNIQUE,
    razorpay_payment_id VARCHAR(100),
    razorpay_refund_id VARCHAR(100),
    amount_paise INTEGER NOT NULL,
    currency VARCHAR(8) NOT NULL DEFAULT 'INR',
    status VARCHAR(32) NOT NULL,
    failure_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE razorpay_webhook_events (
    event_id VARCHAR(128) PRIMARY KEY,
    event_type VARCHAR(64) NOT NULL,
    razorpay_order_id VARCHAR(100),
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Indexes for fast shop queue, guest tracking, cleanup, and payment lookup
CREATE INDEX idx_shops_slug ON shops(slug);
CREATE INDEX idx_orders_shop_status_created ON print_orders(shop_id, status, created_at DESC);
CREATE INDEX idx_orders_guest_token ON print_orders(guest_token);
CREATE INDEX idx_order_files_order_id ON order_files(order_id);
CREATE INDEX idx_order_files_expires_at ON order_files(expires_at) WHERE s3_key IS NOT NULL;
CREATE INDEX idx_payments_order_id ON payments(order_id);
CREATE INDEX idx_payments_rp_order_id ON payments(razorpay_order_id);
