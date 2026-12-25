-- V25__shipment_webhook_logs.sql — Carrier adapter metadata & webhook audit logs
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS shipment_webhook_logs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    carrier VARCHAR(40) NOT NULL,
    tracking_code VARCHAR(64) NULL,
    event_status VARCHAR(40) NOT NULL,
    payload_json JSON NULL,
    signature_valid TINYINT(1) NOT NULL DEFAULT 0,
    processed TINYINT(1) NOT NULL DEFAULT 0,
    error_message VARCHAR(300) NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_swl_tracking (carrier, tracking_code, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- shipments.provider_order_code
SET @sh_poc_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shipments' AND COLUMN_NAME = 'provider_order_code'
);
SET @sh_poc_ddl := IF(@sh_poc_exists = 0, 'ALTER TABLE shipments ADD COLUMN provider_order_code VARCHAR(64) NULL', 'SELECT 1');
PREPARE sh_poc_stmt FROM @sh_poc_ddl; EXECUTE sh_poc_stmt; DEALLOCATE PREPARE sh_poc_stmt;

-- shipments.label_url
SET @sh_lu_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shipments' AND COLUMN_NAME = 'label_url'
);
SET @sh_lu_ddl := IF(@sh_lu_exists = 0, 'ALTER TABLE shipments ADD COLUMN label_url VARCHAR(500) NULL', 'SELECT 1');
PREPARE sh_lu_stmt FROM @sh_lu_ddl; EXECUTE sh_lu_stmt; DEALLOCATE PREPARE sh_lu_stmt;

-- shipments.raw_status
SET @sh_rs_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shipments' AND COLUMN_NAME = 'raw_status'
);
SET @sh_rs_ddl := IF(@sh_rs_exists = 0, 'ALTER TABLE shipments ADD COLUMN raw_status VARCHAR(40) NULL', 'SELECT 1');
PREPARE sh_rs_stmt FROM @sh_rs_ddl; EXECUTE sh_rs_stmt; DEALLOCATE PREPARE sh_rs_stmt;

-- shipments.last_webhook_at
SET @sh_lw_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shipments' AND COLUMN_NAME = 'last_webhook_at'
);
SET @sh_lw_ddl := IF(@sh_lw_exists = 0, 'ALTER TABLE shipments ADD COLUMN last_webhook_at DATETIME NULL', 'SELECT 1');
PREPARE sh_lw_stmt FROM @sh_lw_ddl; EXECUTE sh_lw_stmt; DEALLOCATE PREPARE sh_lw_stmt;

-- shipments.is_sandbox
SET @sh_sb_exists := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shipments' AND COLUMN_NAME = 'is_sandbox'
);
SET @sh_sb_ddl := IF(@sh_sb_exists = 0, 'ALTER TABLE shipments ADD COLUMN is_sandbox TINYINT(1) NOT NULL DEFAULT 1', 'SELECT 1');
PREPARE sh_sb_stmt FROM @sh_sb_ddl; EXECUTE sh_sb_stmt; DEALLOCATE PREPARE sh_sb_stmt;
