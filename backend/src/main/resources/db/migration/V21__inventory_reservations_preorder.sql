-- V21__inventory_reservations_preorder.sql — Inventory soft-lock (15m) & pre-order deposit
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS inventory_reservations (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    reservation_token VARCHAR(64) NOT NULL,
    session_key VARCHAR(128) NOT NULL,
    variant_id BIGINT UNSIGNED NOT NULL,
    location_id BIGINT UNSIGNED NULL,
    order_id BIGINT UNSIGNED NULL,
    quantity INT UNSIGNED NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_inv_res_token (reservation_token),
    KEY idx_inv_res_variant_active (variant_id, status, expires_at),
    KEY idx_inv_res_status_exp (status, expires_at),
    KEY idx_inv_res_session_status (session_key, status),
    KEY idx_inv_res_order (order_id),
    CONSTRAINT fk_inv_res_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id),
    CONSTRAINT fk_inv_res_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE SET NULL,
    CONSTRAINT chk_inv_res_qty CHECK (quantity > 0),
    CONSTRAINT chk_inv_res_status CHECK (status IN ('ACTIVE', 'CONSUMED', 'RELEASED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- products.is_preorder
SET @products_is_preorder_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'products'
      AND COLUMN_NAME = 'is_preorder'
);
SET @products_is_preorder_ddl := IF(
    @products_is_preorder_exists = 0,
    'ALTER TABLE products ADD COLUMN is_preorder TINYINT(1) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE products_is_preorder_stmt FROM @products_is_preorder_ddl;
EXECUTE products_is_preorder_stmt;
DEALLOCATE PREPARE products_is_preorder_stmt;

-- products.preorder_release_at
SET @products_preorder_release_at_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'products'
      AND COLUMN_NAME = 'preorder_release_at'
);
SET @products_preorder_release_at_ddl := IF(
    @products_preorder_release_at_exists = 0,
    'ALTER TABLE products ADD COLUMN preorder_release_at DATETIME NULL',
    'SELECT 1'
);
PREPARE products_preorder_release_at_stmt FROM @products_preorder_release_at_ddl;
EXECUTE products_preorder_release_at_stmt;
DEALLOCATE PREPARE products_preorder_release_at_stmt;

-- products.preorder_deposit_percent
SET @products_preorder_deposit_percent_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'products'
      AND COLUMN_NAME = 'preorder_deposit_percent'
);
SET @products_preorder_deposit_percent_ddl := IF(
    @products_preorder_deposit_percent_exists = 0,
    'ALTER TABLE products ADD COLUMN preorder_deposit_percent TINYINT UNSIGNED NULL',
    'SELECT 1'
);
PREPARE products_preorder_deposit_percent_stmt FROM @products_preorder_deposit_percent_ddl;
EXECUTE products_preorder_deposit_percent_stmt;
DEALLOCATE PREPARE products_preorder_deposit_percent_stmt;

-- orders.order_type (idempotent in case V20 not yet applied)
SET @orders_order_type_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'order_type'
);
SET @orders_order_type_ddl := IF(
    @orders_order_type_exists = 0,
    'ALTER TABLE orders ADD COLUMN order_type VARCHAR(20) NOT NULL DEFAULT ''STANDARD''',
    'SELECT 1'
);
PREPARE orders_order_type_stmt FROM @orders_order_type_ddl;
EXECUTE orders_order_type_stmt;
DEALLOCATE PREPARE orders_order_type_stmt;

-- orders.deposit_amount
SET @orders_deposit_amount_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'deposit_amount'
);
SET @orders_deposit_amount_ddl := IF(
    @orders_deposit_amount_exists = 0,
    'ALTER TABLE orders ADD COLUMN deposit_amount DECIMAL(12,0) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE orders_deposit_amount_stmt FROM @orders_deposit_amount_ddl;
EXECUTE orders_deposit_amount_stmt;
DEALLOCATE PREPARE orders_deposit_amount_stmt;

-- orders.remaining_amount
SET @orders_remaining_amount_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'remaining_amount'
);
SET @orders_remaining_amount_ddl := IF(
    @orders_remaining_amount_exists = 0,
    'ALTER TABLE orders ADD COLUMN remaining_amount DECIMAL(12,0) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE orders_remaining_amount_stmt FROM @orders_remaining_amount_ddl;
EXECUTE orders_remaining_amount_stmt;
DEALLOCATE PREPARE orders_remaining_amount_stmt;

-- orders.balance_due_at
SET @orders_balance_due_at_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'balance_due_at'
);
SET @orders_balance_due_at_ddl := IF(
    @orders_balance_due_at_exists = 0,
    'ALTER TABLE orders ADD COLUMN balance_due_at DATETIME NULL',
    'SELECT 1'
);
PREPARE orders_balance_due_at_stmt FROM @orders_balance_due_at_ddl;
EXECUTE orders_balance_due_at_stmt;
DEALLOCATE PREPARE orders_balance_due_at_stmt;

-- order_items.fulfillment_group
SET @order_items_fulfillment_group_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'order_items'
      AND COLUMN_NAME = 'fulfillment_group'
);
SET @order_items_fulfillment_group_ddl := IF(
    @order_items_fulfillment_group_exists = 0,
    'ALTER TABLE order_items ADD COLUMN fulfillment_group VARCHAR(20) NOT NULL DEFAULT ''READY''',
    'SELECT 1'
);
PREPARE order_items_fulfillment_group_stmt FROM @order_items_fulfillment_group_ddl;
EXECUTE order_items_fulfillment_group_stmt;
DEALLOCATE PREPARE order_items_fulfillment_group_stmt;
