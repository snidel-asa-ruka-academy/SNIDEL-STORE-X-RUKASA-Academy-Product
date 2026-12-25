-- V30__closet_v2_calendar_cpw.sql — Digital Closet v2: Outfit Calendar & Cost-Per-Wear (F08)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS closet_wear_stats (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    item_source VARCHAR(16) NOT NULL,
    item_ref_id BIGINT UNSIGNED NOT NULL,
    wear_count INT UNSIGNED NOT NULL DEFAULT 0,
    last_worn_at DATETIME NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cws_user_source_ref (user_id, item_source, item_ref_id),
    CONSTRAINT fk_cws_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_cws_source CHECK (item_source IN ('PURCHASED', 'CUSTOM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS outfit_calendar_entries (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    planned_date DATE NOT NULL,
    title VARCHAR(120) NULL,
    occasion VARCHAR(32) NULL,
    weather_summary VARCHAR(120) NULL,
    items_json JSON NOT NULL,
    worn TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_oce_user_date (user_id, planned_date),
    CONSTRAINT fk_oce_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @ci_pp := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'closet_items' AND COLUMN_NAME = 'purchase_price');
SET @ddl1 := IF(@ci_pp = 0, 'ALTER TABLE closet_items ADD COLUMN purchase_price DECIMAL(12,0) NULL', 'SELECT 1');
PREPARE p1 FROM @ddl1; EXECUTE p1; DEALLOCATE PREPARE p1;

SET @ci_br := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'closet_items' AND COLUMN_NAME = 'brand');
SET @ddl2 := IF(@ci_br = 0, 'ALTER TABLE closet_items ADD COLUMN brand VARCHAR(80) NULL', 'SELECT 1');
PREPARE p2 FROM @ddl2; EXECUTE p2; DEALLOCATE PREPARE p2;
