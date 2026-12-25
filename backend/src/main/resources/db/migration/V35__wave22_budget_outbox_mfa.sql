-- V35__wave22_budget_outbox_mfa.sql
-- Wave 22: Campaign Budget (vouchers/promotions), idempotent voucher rollback ledger,
-- Event-driven notification outbox with retry queue, and opt-in Admin TOTP MFA.
-- MySQL 8 / TiDB compatible.

ALTER TABLE vouchers
    ADD COLUMN max_budget DECIMAL(14,0) NULL,
    ADD COLUMN used_budget DECIMAL(14,0) NOT NULL DEFAULT 0;

ALTER TABLE voucher_usages
    ADD COLUMN discount_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
    ADD COLUMN released_at DATETIME NULL;

ALTER TABLE promotion_rules
    ADD COLUMN max_budget DECIMAL(14,0) NULL,
    ADD COLUMN used_budget DECIMAL(14,0) NOT NULL DEFAULT 0;

ALTER TABLE users
    ADD COLUMN mfa_enabled TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN mfa_secret_enc VARCHAR(255) NULL;

CREATE TABLE IF NOT EXISTS notification_outbox (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    event_type VARCHAR(64) NOT NULL,
    recipient_email VARCHAR(255) NULL,
    recipient_user_id BIGINT UNSIGNED NULL,
    subject VARCHAR(255) NOT NULL,
    payload_json TEXT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    last_error VARCHAR(500) NULL,
    next_attempt_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_outbox_status_next (status, next_attempt_at),
    KEY idx_outbox_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
