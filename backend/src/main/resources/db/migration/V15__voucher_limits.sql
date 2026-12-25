-- V15__voucher_limits.sql — Voucher anti-abuse: per_user_limit, first_order_only, voucher_usages ledger
-- MySQL 8 / TiDB compatible, idempotent.

-- vouchers.per_user_limit
SET @voucher_per_user_limit_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'vouchers'
      AND COLUMN_NAME = 'per_user_limit'
);

SET @voucher_per_user_limit_ddl := IF(
    @voucher_per_user_limit_exists = 0,
    'ALTER TABLE vouchers ADD COLUMN per_user_limit INT UNSIGNED NULL AFTER usage_limit',
    'SELECT 1'
);

PREPARE voucher_per_user_limit_stmt FROM @voucher_per_user_limit_ddl;
EXECUTE voucher_per_user_limit_stmt;
DEALLOCATE PREPARE voucher_per_user_limit_stmt;

-- vouchers.first_order_only
SET @voucher_first_order_only_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'vouchers'
      AND COLUMN_NAME = 'first_order_only'
);

SET @voucher_first_order_only_ddl := IF(
    @voucher_first_order_only_exists = 0,
    'ALTER TABLE vouchers ADD COLUMN first_order_only TINYINT(1) NOT NULL DEFAULT 0 AFTER per_user_limit',
    'SELECT 1'
);

PREPARE voucher_first_order_only_stmt FROM @voucher_first_order_only_ddl;
EXECUTE voucher_first_order_only_stmt;
DEALLOCATE PREPARE voucher_first_order_only_stmt;

CREATE TABLE IF NOT EXISTS voucher_usages (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    voucher_id BIGINT UNSIGNED NOT NULL,
    order_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NULL,
    guest_email VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_voucher_usages_voucher_order (voucher_id, order_id),
    KEY idx_voucher_usages_voucher_user (voucher_id, user_id),
    KEY idx_voucher_usages_voucher_guest (voucher_id, guest_email),
    CONSTRAINT fk_voucher_usages_voucher FOREIGN KEY (voucher_id) REFERENCES vouchers (id),
    CONSTRAINT fk_voucher_usages_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Backfill WELCOME10: one redemption per user, first order only (idempotent).
UPDATE vouchers
   SET per_user_limit = 1,
       first_order_only = 1
 WHERE code = 'WELCOME10'
   AND per_user_limit IS NULL;
