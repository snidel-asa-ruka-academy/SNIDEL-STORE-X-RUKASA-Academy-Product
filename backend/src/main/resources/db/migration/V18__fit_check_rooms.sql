-- V18__fit_check_rooms.sql — Co-Shopping Fit-Check Rooms (shareable voting)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS fit_check_rooms (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    room_code VARCHAR(32) NOT NULL,
    title VARCHAR(120) NOT NULL,
    creator_name VARCHAR(80) NOT NULL,
    product_slugs_json VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fit_check_rooms_room_code (room_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS fit_check_votes (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    room_id BIGINT UNSIGNED NOT NULL,
    product_slug VARCHAR(220) NOT NULL,
    voter_name VARCHAR(60) NOT NULL,
    reaction VARCHAR(20) NOT NULL DEFAULT 'LOVE',
    comment VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_fit_check_votes_room (room_id, created_at),
    CONSTRAINT fk_fit_check_votes_room FOREIGN KEY (room_id) REFERENCES fit_check_rooms (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
