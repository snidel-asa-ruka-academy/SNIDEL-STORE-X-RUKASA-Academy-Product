-- V26__promotions_bundles_gwp.sql — Shop-the-Look Bundle & Gift-with-Purchase (F03)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS promotion_rules (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(500) NULL,
    rule_type VARCHAR(24) NOT NULL,
    priority INT NOT NULL DEFAULT 0,
    stackable_with_voucher TINYINT(1) NOT NULL DEFAULT 0,
    min_order_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
    min_items INT UNSIGNED NOT NULL DEFAULT 2,
    discount_percent INT NULL,
    discount_amount DECIMAL(12,0) NULL,
    max_discount DECIMAL(12,0) NULL,
    gwp_variant_id BIGINT UNSIGNED NULL,
    gwp_quantity INT UNSIGNED NOT NULL DEFAULT 1,
    starts_at DATETIME NULL,
    expires_at DATETIME NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_promo_code (code),
    KEY idx_promo_active_window (active, starts_at, expires_at, priority),
    CONSTRAINT fk_promo_gwp_variant FOREIGN KEY (gwp_variant_id) REFERENCES product_variants (id),
    CONSTRAINT chk_promo_type CHECK (rule_type IN ('BUNDLE_PERCENT', 'BUNDLE_FIXED', 'GWP'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS promotion_rule_products (
    rule_id BIGINT UNSIGNED NOT NULL,
    product_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (rule_id, product_id),
    CONSTRAINT fk_prp_rule FOREIGN KEY (rule_id) REFERENCES promotion_rules (id) ON DELETE CASCADE,
    CONSTRAINT fk_prp_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @oi_gift_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_items' AND COLUMN_NAME = 'is_gift');
SET @oi_gift_ddl := IF(@oi_gift_exists = 0, 'ALTER TABLE order_items ADD COLUMN is_gift TINYINT(1) NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE s1 FROM @oi_gift_ddl; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @oi_pr_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_items' AND COLUMN_NAME = 'promotion_rule_id');
SET @oi_pr_ddl := IF(@oi_pr_exists = 0, 'ALTER TABLE order_items ADD COLUMN promotion_rule_id BIGINT UNSIGNED NULL', 'SELECT 1');
PREPARE s2 FROM @oi_pr_ddl; EXECUTE s2; DEALLOCATE PREPARE s2;

SET @o_apc_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'applied_promotion_code');
SET @o_apc_ddl := IF(@o_apc_exists = 0, 'ALTER TABLE orders ADD COLUMN applied_promotion_code VARCHAR(50) NULL', 'SELECT 1');
PREPARE s3 FROM @o_apc_ddl; EXECUTE s3; DEALLOCATE PREPARE s3;

INSERT IGNORE INTO promotion_rules (code, name, description, rule_type, priority, stackable_with_voucher, min_order_amount, min_items, discount_percent, max_discount, active)
VALUES ('LOOK_BUNDLE_10', 'Giảm 10% khi mua trọn bộ từ 2 món', 'Ưu đãi tự động giảm 10% (tối đa 500.000₫) khi chọn từ 2 thiết kế trở lên.', 'BUNDLE_PERCENT', 10, 0, 1500000, 2, 10, 500000, 1);
