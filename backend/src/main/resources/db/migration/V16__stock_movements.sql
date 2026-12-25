-- V16__stock_movements.sql — Stock movement ledger for variant inventory changes
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS stock_movements (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    variant_id BIGINT UNSIGNED NOT NULL,
    delta INT NOT NULL,
    before_stock INT UNSIGNED NOT NULL,
    after_stock INT UNSIGNED NOT NULL,
    reason_type VARCHAR(32) NOT NULL,
    reference_code VARCHAR(64) NULL,
    actor_type VARCHAR(20) NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    note VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_stock_movements_variant_created (variant_id, created_at),
    CONSTRAINT fk_stock_movements_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
