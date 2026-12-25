-- V24__product_events_analytics.sql — Internal Funnel & AI Attribution Analytics
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS product_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    session_id VARCHAR(64) NOT NULL,
    user_id BIGINT UNSIGNED NULL,
    event_type VARCHAR(40) NOT NULL,
    product_id BIGINT UNSIGNED NULL,
    order_code VARCHAR(32) NULL,
    platform VARCHAR(16) NOT NULL DEFAULT 'WEB',
    metadata JSON NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_pe_created_type (created_at, event_type),
    KEY idx_pe_session_created (session_id, created_at),
    KEY idx_pe_order (order_code),
    CONSTRAINT fk_pe_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_pe_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
