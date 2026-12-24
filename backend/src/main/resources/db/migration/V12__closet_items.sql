-- V12__closet_items.sql — Digital Closet (Tủ đồ cá nhân)
-- MySQL 8 / TiDB compatible, idempotent.
CREATE TABLE IF NOT EXISTS closet_items (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    name VARCHAR(160) NOT NULL,
    category VARCHAR(60) NOT NULL,
    color_name VARCHAR(60) NULL,
    notes VARCHAR(300) NULL,
    image_url VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_closet_items_user_created (user_id, created_at),
    CONSTRAINT fk_closet_items_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
