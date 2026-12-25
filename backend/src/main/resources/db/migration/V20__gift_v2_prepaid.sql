-- V20__gift_v2_prepaid.sql — Gift Concierge v2: prepaid shadow order flow
-- MySQL 8 / TiDB compatible, idempotent.

-- orders.order_type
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

-- gift_orders.order_id
SET @gift_order_id_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'order_id'
);
SET @gift_order_id_ddl := IF(
    @gift_order_id_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN order_id BIGINT UNSIGNED NULL',
    'SELECT 1'
);
PREPARE gift_order_id_stmt FROM @gift_order_id_ddl;
EXECUTE gift_order_id_stmt;
DEALLOCATE PREPARE gift_order_id_stmt;

-- gift_orders.payment_status
SET @gift_payment_status_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'payment_status'
);
SET @gift_payment_status_ddl := IF(
    @gift_payment_status_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN payment_status VARCHAR(24) NOT NULL DEFAULT ''UNPAID''',
    'SELECT 1'
);
PREPARE gift_payment_status_stmt FROM @gift_payment_status_ddl;
EXECUTE gift_payment_status_stmt;
DEALLOCATE PREPARE gift_payment_status_stmt;

-- gift_orders.card_theme
SET @gift_card_theme_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'card_theme'
);
SET @gift_card_theme_ddl := IF(
    @gift_card_theme_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN card_theme VARCHAR(16) NOT NULL DEFAULT ''1023''',
    'SELECT 1'
);
PREPARE gift_card_theme_stmt FROM @gift_card_theme_ddl;
EXECUTE gift_card_theme_stmt;
DEALLOCATE PREPARE gift_card_theme_stmt;

-- gift_orders.amount_snapshot
SET @gift_amount_snapshot_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'amount_snapshot'
);
SET @gift_amount_snapshot_ddl := IF(
    @gift_amount_snapshot_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN amount_snapshot DECIMAL(12,0) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE gift_amount_snapshot_stmt FROM @gift_amount_snapshot_ddl;
EXECUTE gift_amount_snapshot_stmt;
DEALLOCATE PREPARE gift_amount_snapshot_stmt;

-- gift_orders.scheduled_send_at
SET @gift_scheduled_send_at_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'scheduled_send_at'
);
SET @gift_scheduled_send_at_ddl := IF(
    @gift_scheduled_send_at_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN scheduled_send_at DATETIME NULL',
    'SELECT 1'
);
PREPARE gift_scheduled_send_at_stmt FROM @gift_scheduled_send_at_ddl;
EXECUTE gift_scheduled_send_at_stmt;
DEALLOCATE PREPARE gift_scheduled_send_at_stmt;

-- gift_orders.sent_at
SET @gift_sent_at_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'sent_at'
);
SET @gift_sent_at_ddl := IF(
    @gift_sent_at_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN sent_at DATETIME NULL',
    'SELECT 1'
);
PREPARE gift_sent_at_stmt FROM @gift_sent_at_ddl;
EXECUTE gift_sent_at_stmt;
DEALLOCATE PREPARE gift_sent_at_stmt;

-- gift_orders.expires_at
SET @gift_expires_at_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND COLUMN_NAME = 'expires_at'
);
SET @gift_expires_at_ddl := IF(
    @gift_expires_at_exists = 0,
    'ALTER TABLE gift_orders ADD COLUMN expires_at DATETIME NULL',
    'SELECT 1'
);
PREPARE gift_expires_at_stmt FROM @gift_expires_at_ddl;
EXECUTE gift_expires_at_stmt;
DEALLOCATE PREPARE gift_expires_at_stmt;

-- gift_orders index idx_gift_orders_order
SET @gift_idx_order_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND INDEX_NAME = 'idx_gift_orders_order'
);
SET @gift_idx_order_ddl := IF(
    @gift_idx_order_exists = 0,
    'ALTER TABLE gift_orders ADD KEY idx_gift_orders_order (order_id)',
    'SELECT 1'
);
PREPARE gift_idx_order_stmt FROM @gift_idx_order_ddl;
EXECUTE gift_idx_order_stmt;
DEALLOCATE PREPARE gift_idx_order_stmt;

-- gift_orders index idx_gift_orders_sched
SET @gift_idx_sched_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND INDEX_NAME = 'idx_gift_orders_sched'
);
SET @gift_idx_sched_ddl := IF(
    @gift_idx_sched_exists = 0,
    'ALTER TABLE gift_orders ADD KEY idx_gift_orders_sched (status, payment_status, scheduled_send_at)',
    'SELECT 1'
);
PREPARE gift_idx_sched_stmt FROM @gift_idx_sched_ddl;
EXECUTE gift_idx_sched_stmt;
DEALLOCATE PREPARE gift_idx_sched_stmt;

-- gift_orders index idx_gift_orders_exp
SET @gift_idx_exp_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND INDEX_NAME = 'idx_gift_orders_exp'
);
SET @gift_idx_exp_ddl := IF(
    @gift_idx_exp_exists = 0,
    'ALTER TABLE gift_orders ADD KEY idx_gift_orders_exp (status, expires_at)',
    'SELECT 1'
);
PREPARE gift_idx_exp_stmt FROM @gift_idx_exp_ddl;
EXECUTE gift_idx_exp_stmt;
DEALLOCATE PREPARE gift_idx_exp_stmt;

-- gift_orders FK fk_gift_orders_order
SET @gift_fk_order_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'gift_orders'
      AND CONSTRAINT_NAME = 'fk_gift_orders_order'
      AND CONSTRAINT_TYPE = 'FOREIGN KEY'
);
SET @gift_fk_order_ddl := IF(
    @gift_fk_order_exists = 0,
    'ALTER TABLE gift_orders ADD CONSTRAINT fk_gift_orders_order FOREIGN KEY (order_id) REFERENCES orders (id)',
    'SELECT 1'
);
PREPARE gift_fk_order_stmt FROM @gift_fk_order_ddl;
EXECUTE gift_fk_order_stmt;
DEALLOCATE PREPARE gift_fk_order_stmt;
