-- V28__abandoned_cart_and_price_alerts.sql — Cart Recovery & Wishlist Price-Drop Alert (F06)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS cart_recovery_logs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    cart_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    stage VARCHAR(16) NOT NULL,
    cart_updated_at_snapshot DATETIME NOT NULL,
    voucher_code VARCHAR(50) NULL,
    sent_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    recovered_order_code VARCHAR(32) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_crl_cart_stage_snap (cart_id, stage, cart_updated_at_snapshot),
    KEY idx_crl_user_sent (user_id, sent_at),
    CONSTRAINT fk_crl_cart FOREIGN KEY (cart_id) REFERENCES carts (id) ON DELETE CASCADE,
    CONSTRAINT fk_crl_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS price_drop_alerts_log (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    product_id BIGINT UNSIGNED NOT NULL,
    variant_id BIGINT UNSIGNED NOT NULL,
    old_price DECIMAL(12,0) NOT NULL,
    new_price DECIMAL(12,0) NOT NULL,
    sent_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_pda_user_var_sent (user_id, variant_id, sent_at),
    CONSTRAINT fk_pda_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_pda_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE,
    CONSTRAINT fk_pda_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @u_mo_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'marketing_opt_in');
SET @u_mo_ddl := IF(@u_mo_exists = 0, 'ALTER TABLE users ADD COLUMN marketing_opt_in TINYINT(1) NOT NULL DEFAULT 1', 'SELECT 1');
PREPARE s1 FROM @u_mo_ddl; EXECUTE s1; DEALLOCATE PREPARE s1;
