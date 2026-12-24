-- V11__user_lookbooks.sql — User Lookbooks ("My Select" shareable)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS user_lookbooks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    share_slug VARCHAR(64) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(500) NULL,
    edition_code VARCHAR(16) NULL,
    view_count INT UNSIGNED NOT NULL DEFAULT 0,
    is_public TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_lookbooks_share_slug (share_slug),
    KEY idx_user_lookbooks_user_created (user_id, created_at),
    CONSTRAINT fk_user_lookbooks_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_lookbook_items (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    lookbook_id BIGINT UNSIGNED NOT NULL,
    product_id BIGINT UNSIGNED NOT NULL,
    display_order INT NOT NULL DEFAULT 0,
    note VARCHAR(200) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_lookbook_items_lookbook_product (lookbook_id, product_id),
    KEY idx_user_lookbook_items_lookbook_order (lookbook_id, display_order),
    KEY idx_user_lookbook_items_product (product_id),
    CONSTRAINT fk_user_lookbook_items_lookbook FOREIGN KEY (lookbook_id) REFERENCES user_lookbooks (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_lookbook_items_product FOREIGN KEY (product_id) REFERENCES products (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
