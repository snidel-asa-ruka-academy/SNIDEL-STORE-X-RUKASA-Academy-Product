-- V33__product_review_summaries.sql — AI Review Summarizer cache (F12a)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS product_review_summaries (
    product_id BIGINT UNSIGNED NOT NULL,
    review_count_snapshot INT UNSIGNED NOT NULL DEFAULT 0,
    pros_summary VARCHAR(400) NOT NULL,
    caution_summary VARCHAR(400) NOT NULL,
    fit_verdict VARCHAR(250) NOT NULL,
    model_name VARCHAR(64) NOT NULL,
    generated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (product_id),
    CONSTRAINT fk_prs_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
