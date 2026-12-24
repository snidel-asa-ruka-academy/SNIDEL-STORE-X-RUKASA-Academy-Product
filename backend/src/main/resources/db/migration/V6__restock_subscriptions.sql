-- V6__restock_subscriptions.sql — Product restock subscriptions (back-in-stock notifications)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS restock_subscriptions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    product_id BIGINT UNSIGNED NOT NULL,
    variant_id BIGINT UNSIGNED NOT NULL,
    email VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notified_at DATETIME NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_restock_subscriptions_variant_email (variant_id, email),
    KEY idx_restock_subscriptions_status (status),
    CONSTRAINT fk_restock_subscriptions_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_restock_subscriptions_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
