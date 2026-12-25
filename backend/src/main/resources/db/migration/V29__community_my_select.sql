-- V29__community_my_select.sql — Community My Select Feed & Styling Challenges (F07)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS styling_challenges (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    slug VARCHAR(80) NOT NULL,
    title VARCHAR(160) NOT NULL,
    brief VARCHAR(600) NOT NULL,
    edition_code VARCHAR(16) NULL,
    cover_image_url VARCHAR(500) NULL,
    starts_at DATETIME NOT NULL,
    ends_at DATETIME NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sc_slug (slug)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lookbook_likes (
    lookbook_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (lookbook_id, user_id),
    CONSTRAINT fk_ll_lookbook FOREIGN KEY (lookbook_id) REFERENCES user_lookbooks (id) ON DELETE CASCADE,
    CONSTRAINT fk_ll_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS creator_follows (
    follower_user_id BIGINT UNSIGNED NOT NULL,
    creator_user_id BIGINT UNSIGNED NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (follower_user_id, creator_user_id),
    CONSTRAINT fk_cf_follower FOREIGN KEY (follower_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_cf_creator FOREIGN KEY (creator_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_cf_no_self CHECK (follower_user_id <> creator_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @ul_occ := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'occasion_tag');
SET @ddl1 := IF(@ul_occ = 0, 'ALTER TABLE user_lookbooks ADD COLUMN occasion_tag VARCHAR(32) NULL', 'SELECT 1');
PREPARE p1 FROM @ddl1; EXECUTE p1; DEALLOCATE PREPARE p1;

SET @ul_h := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'creator_height_cm');
SET @ddl2 := IF(@ul_h = 0, 'ALTER TABLE user_lookbooks ADD COLUMN creator_height_cm INT NULL', 'SELECT 1');
PREPARE p2 FROM @ddl2; EXECUTE p2; DEALLOCATE PREPARE p2;

SET @ul_w := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'creator_weight_kg');
SET @ddl3 := IF(@ul_w = 0, 'ALTER TABLE user_lookbooks ADD COLUMN creator_weight_kg INT NULL', 'SELECT 1');
PREPARE p3 FROM @ddl3; EXECUTE p3; DEALLOCATE PREPARE p3;

SET @ul_lc := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'like_count');
SET @ddl4 := IF(@ul_lc = 0, 'ALTER TABLE user_lookbooks ADD COLUMN like_count INT UNSIGNED NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE p4 FROM @ddl4; EXECUTE p4; DEALLOCATE PREPARE p4;

SET @ul_ch := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'challenge_id');
SET @ddl5 := IF(@ul_ch = 0, 'ALTER TABLE user_lookbooks ADD COLUMN challenge_id BIGINT UNSIGNED NULL', 'SELECT 1');
PREPARE p5 FROM @ddl5; EXECUTE p5; DEALLOCATE PREPARE p5;

SET @ul_f := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND COLUMN_NAME = 'featured');
SET @ddl6 := IF(@ul_f = 0, 'ALTER TABLE user_lookbooks ADD COLUMN featured TINYINT(1) NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE p6 FROM @ddl6; EXECUTE p6; DEALLOCATE PREPARE p6;

SET @ul_idx := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_lookbooks' AND INDEX_NAME = 'idx_ul_public_feed');
SET @ddl7 := IF(@ul_idx = 0, 'ALTER TABLE user_lookbooks ADD KEY idx_ul_public_feed (is_public, featured, like_count, created_at)', 'SELECT 1');
PREPARE p7 FROM @ddl7; EXECUTE p7; DEALLOCATE PREPARE p7;
