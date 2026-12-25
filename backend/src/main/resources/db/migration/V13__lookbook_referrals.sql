-- V13__lookbook_referrals.sql — Lookbook social referral tracking
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS lookbook_referrals (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    lookbook_id BIGINT UNSIGNED NOT NULL,
    share_slug VARCHAR(64) NOT NULL,
    order_code VARCHAR(32) NOT NULL,
    buyer_user_id BIGINT UNSIGNED NULL,
    reward_voucher_code VARCHAR(50) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RECORDED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_lookbook_referrals_slug_order (share_slug, order_code),
    KEY idx_lookbook_referrals_lookbook_status (lookbook_id, status),
    CONSTRAINT fk_lookbook_referrals_lookbook FOREIGN KEY (lookbook_id) REFERENCES user_lookbooks (id) ON DELETE CASCADE,
    CONSTRAINT fk_lookbook_referrals_buyer FOREIGN KEY (buyer_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
