-- V7__vouchers.sql — Vouchers (PERCENT / FIXED / FREESHIP) + orders.voucher_code
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS vouchers (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) NOT NULL,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    discount_type VARCHAR(20) NOT NULL,
    discount_value DECIMAL(12, 0) NOT NULL,
    max_discount DECIMAL(12, 0) NULL,
    min_order_amount DECIMAL(12, 0) NOT NULL DEFAULT 0,
    usage_limit INT UNSIGNED NULL,
    used_count INT UNSIGNED NOT NULL DEFAULT 0,
    starts_at DATETIME NULL,
    expires_at DATETIME NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vouchers_code (code),
    KEY idx_vouchers_active_window (active, starts_at, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO vouchers
    (code, title, description, discount_type, discount_value, max_discount, min_order_amount, usage_limit, used_count, starts_at, expires_at, active)
VALUES
    ('WELCOME10', 'Giảm 10% tối đa 300.000₫', 'Ưu đãi chào mừng: giảm 10% cho mọi đơn hàng, tối đa 300.000₫.', 'PERCENT', 10, 300000, 0, NULL, 0, NULL, NULL, 1),
    ('SNIDEL200', 'Giảm 200.000₫ cho đơn từ 2.000.000₫', 'Giảm ngay 200.000₫ khi đơn hàng đạt giá trị tối thiểu 2.000.000₫.', 'FIXED', 200000, NULL, 2000000, NULL, 0, NULL, NULL, 1),
    ('FREESHIP', 'Miễn phí vận chuyển cho đơn từ 1.000.000₫', 'Miễn phí vận chuyển cho đơn hàng đạt giá trị tối thiểu 1.000.000₫.', 'FREESHIP', 0, NULL, 1000000, NULL, 0, NULL, NULL, 1);

-- Add orders.voucher_code idempotently (MySQL 8 has no ADD COLUMN IF NOT EXISTS).
SET @orders_voucher_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'voucher_code'
);

SET @orders_voucher_column_ddl := IF(
    @orders_voucher_column_exists = 0,
    'ALTER TABLE orders ADD COLUMN voucher_code VARCHAR(50) NULL AFTER idempotency_key',
    'SELECT 1'
);

PREPARE orders_voucher_column_stmt FROM @orders_voucher_column_ddl;
EXECUTE orders_voucher_column_stmt;
DEALLOCATE PREPARE orders_voucher_column_stmt;
