-- V27__bopis_store_inventory.sql — Click & Collect / Boutique Multi-location Inventory (F05)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS store_locations (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(150) NOT NULL,
    city VARCHAR(80) NOT NULL,
    address VARCHAR(300) NOT NULL,
    phone VARCHAR(20) NULL,
    opening_hours VARCHAR(120) NULL,
    pickup_enabled TINYINT(1) NOT NULL DEFAULT 0,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_store_locations_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS variant_location_stocks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    variant_id BIGINT UNSIGNED NOT NULL,
    location_id BIGINT UNSIGNED NOT NULL,
    stock INT UNSIGNED NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vls_var_loc (variant_id, location_id),
    CONSTRAINT fk_vls_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id) ON DELETE CASCADE,
    CONSTRAINT fk_vls_location FOREIGN KEY (location_id) REFERENCES store_locations (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO store_locations (code, name, city, address, phone, opening_hours, pickup_enabled, active)
VALUES
    ('ONLINE_WAREHOUSE', 'Kho Online Trung Tâm', 'TP. Hồ Chí Minh', 'Kho trung tâm (không đón khách trực tiếp)', NULL, NULL, 0, 1),
    ('HCM_BOUTIQUE', 'SNIDEL Boutique TP.HCM (Demo)', 'TP. Hồ Chí Minh', 'Quận 1, TP. Hồ Chí Minh (địa chỉ mẫu)', NULL, '10:00 – 21:00', 1, 1),
    ('HN_BOUTIQUE', 'SNIDEL Boutique Hà Nội (Demo)', 'Hà Nội', 'Hoàn Kiếm, Hà Nội (địa chỉ mẫu)', NULL, '10:00 – 21:00', 1, 1);

-- Backfill all existing variant stock into ONLINE_WAREHOUSE (never invent fake boutique stock).
INSERT IGNORE INTO variant_location_stocks (variant_id, location_id, stock)
SELECT v.id, l.id, v.stock
FROM product_variants v
CROSS JOIN store_locations l
WHERE l.code = 'ONLINE_WAREHOUSE';

SET @o_ft_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'fulfillment_type');
SET @o_ft_ddl := IF(@o_ft_exists = 0, 'ALTER TABLE orders ADD COLUMN fulfillment_type VARCHAR(20) NOT NULL DEFAULT ''DELIVERY''', 'SELECT 1');
PREPARE s1 FROM @o_ft_ddl; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @o_pl_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'pickup_location_id');
SET @o_pl_ddl := IF(@o_pl_exists = 0, 'ALTER TABLE orders ADD COLUMN pickup_location_id BIGINT UNSIGNED NULL', 'SELECT 1');
PREPARE s2 FROM @o_pl_ddl; EXECUTE s2; DEALLOCATE PREPARE s2;

SET @o_pc_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'pickup_code');
SET @o_pc_ddl := IF(@o_pc_exists = 0, 'ALTER TABLE orders ADD COLUMN pickup_code VARCHAR(16) NULL', 'SELECT 1');
PREPARE s3 FROM @o_pc_ddl; EXECUTE s3; DEALLOCATE PREPARE s3;

SET @o_pe_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND COLUMN_NAME = 'pickup_expires_at');
SET @o_pe_ddl := IF(@o_pe_exists = 0, 'ALTER TABLE orders ADD COLUMN pickup_expires_at DATETIME NULL', 'SELECT 1');
PREPARE s4 FROM @o_pe_ddl; EXECUTE s4; DEALLOCATE PREPARE s4;
