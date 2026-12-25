-- V22__loyalty_and_store_credit.sql — SNIDEL Club Loyalty & Store Credit wallet
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS loyalty_tiers_config (
    tier_code VARCHAR(20) NOT NULL,
    display_name VARCHAR(60) NOT NULL,
    min_lifetime_spend DECIMAL(12,0) NOT NULL DEFAULT 0,
    points_multiplier DECIMAL(4,2) NOT NULL DEFAULT 1.00,
    early_access_hours INT UNSIGNED NOT NULL DEFAULT 0,
    free_shipping TINYINT(1) NOT NULL DEFAULT 0,
    display_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (tier_code),
    CONSTRAINT chk_ltc_min_spend CHECK (min_lifetime_spend >= 0),
    CONSTRAINT chk_ltc_multiplier CHECK (points_multiplier >= 1.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO loyalty_tiers_config
    (tier_code, display_name, min_lifetime_spend, points_multiplier, early_access_hours, free_shipping, display_order)
VALUES
    ('SILVER', 'Silver', 0, 1.00, 0, 0, 1),
    ('GOLD', 'Gold', 10000000, 1.50, 1, 0, 2),
    ('MUSE_VIP', 'Muse VIP', 25000000, 2.00, 2, 1, 3);

CREATE TABLE IF NOT EXISTS loyalty_accounts (
    user_id BIGINT UNSIGNED NOT NULL,
    tier VARCHAR(20) NOT NULL DEFAULT 'SILVER',
    lifetime_spend DECIMAL(12,0) NOT NULL DEFAULT 0,
    points_balance INT NOT NULL DEFAULT 0,
    store_credit_balance DECIMAL(12,0) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    KEY idx_la_tier (tier),
    CONSTRAINT fk_la_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_la_lifetime_spend CHECK (lifetime_spend >= 0),
    CONSTRAINT chk_la_points_non_neg CHECK (points_balance >= 0),
    CONSTRAINT chk_la_credit_non_neg CHECK (store_credit_balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS loyalty_transactions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    tx_type VARCHAR(32) NOT NULL,
    points_delta INT NOT NULL,
    balance_after INT NOT NULL,
    reference_code VARCHAR(64) NOT NULL,
    note VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ltx_user_type_ref (user_id, tx_type, reference_code),
    KEY idx_ltx_user_created (user_id, created_at),
    CONSTRAINT fk_ltx_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS store_credit_transactions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    tx_type VARCHAR(32) NOT NULL,
    amount_delta DECIMAL(12,0) NOT NULL,
    balance_after DECIMAL(12,0) NOT NULL,
    reference_code VARCHAR(64) NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    note VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sctx_user_type_ref (user_id, tx_type, reference_code),
    KEY idx_sctx_user_created (user_id, created_at),
    CONSTRAINT fk_sctx_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_sctx_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- orders.store_credit_used
SET @orders_scu_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'store_credit_used'
);
SET @orders_scu_ddl := IF(
    @orders_scu_exists = 0,
    'ALTER TABLE orders ADD COLUMN store_credit_used DECIMAL(12,0) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE orders_scu_stmt FROM @orders_scu_ddl;
EXECUTE orders_scu_stmt;
DEALLOCATE PREPARE orders_scu_stmt;

-- orders.points_earned
SET @orders_pe_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'orders'
      AND COLUMN_NAME = 'points_earned'
);
SET @orders_pe_ddl := IF(
    @orders_pe_exists = 0,
    'ALTER TABLE orders ADD COLUMN points_earned INT NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE orders_pe_stmt FROM @orders_pe_ddl;
EXECUTE orders_pe_stmt;
DEALLOCATE PREPARE orders_pe_stmt;

-- lookbook_referrals.reward_credit_amount
SET @lr_rca_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'lookbook_referrals'
      AND COLUMN_NAME = 'reward_credit_amount'
);
SET @lr_rca_ddl := IF(
    @lr_rca_exists = 0,
    'ALTER TABLE lookbook_referrals ADD COLUMN reward_credit_amount DECIMAL(12,0) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE lr_rca_stmt FROM @lr_rca_ddl;
EXECUTE lr_rca_stmt;
DEALLOCATE PREPARE lr_rca_stmt;
