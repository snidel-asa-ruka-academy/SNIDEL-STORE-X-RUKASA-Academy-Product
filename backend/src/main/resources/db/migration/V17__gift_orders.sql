-- V17__gift_orders.sql — Editorial Gift Concierge (gift orders)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS gift_orders (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    gift_token VARCHAR(64) NOT NULL,
    sender_user_id BIGINT UNSIGNED NULL,
    sender_name VARCHAR(120) NOT NULL,
    recipient_name VARCHAR(120) NOT NULL,
    gift_message VARCHAR(500) NULL,
    product_id BIGINT UNSIGNED NOT NULL,
    selected_variant_id BIGINT UNSIGNED NULL,
    recipient_phone VARCHAR(20) NULL,
    shipping_address VARCHAR(500) NULL,
    edition_code VARCHAR(16) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING_CLAIM',
    claimed_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_gift_orders_gift_token (gift_token),
    KEY idx_gift_orders_sender (sender_user_id, created_at),
    CONSTRAINT fk_gift_orders_sender FOREIGN KEY (sender_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_gift_orders_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_gift_orders_variant FOREIGN KEY (selected_variant_id) REFERENCES product_variants (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
