-- V32__styling_appointments.sql — Private Styling Appointment / Clienteling 1-1 (F10)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS styling_appointments (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    appointment_code VARCHAR(32) NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    stylist_user_id BIGINT UNSIGNED NULL,
    mode VARCHAR(16) NOT NULL,
    location_code VARCHAR(32) NULL,
    scheduled_at DATETIME NOT NULL,
    duration_minutes INT NOT NULL DEFAULT 30,
    occasion_note VARCHAR(500) NULL,
    share_closet_consent TINYINT(1) NOT NULL DEFAULT 0,
    personal_color_season VARCHAR(32) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
    curated_lookbook_id BIGINT UNSIGNED NULL,
    stylist_notes VARCHAR(1000) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sa_code (appointment_code),
    KEY idx_sa_user_sched (user_id, scheduled_at),
    KEY idx_sa_status_sched (status, scheduled_at),
    CONSTRAINT fk_sa_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_sa_stylist FOREIGN KEY (stylist_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_sa_lookbook FOREIGN KEY (curated_lookbook_id) REFERENCES user_lookbooks (id) ON DELETE SET NULL,
    CONSTRAINT chk_sa_mode CHECK (mode IN ('ONLINE', 'BOUTIQUE')),
    CONSTRAINT chk_sa_status CHECK (status IN ('REQUESTED', 'CONFIRMED', 'COMPLETED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
