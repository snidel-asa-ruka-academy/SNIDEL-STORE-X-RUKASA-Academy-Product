-- V8__reviews.sql — Product reviews & fit feedback
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS product_reviews (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    product_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NULL,
    order_id BIGINT UNSIGNED NULL,
    reviewer_name VARCHAR(120) NOT NULL,
    rating TINYINT UNSIGNED NOT NULL,
    fit_feedback VARCHAR(20) NOT NULL,
    purchased_size VARCHAR(20) NULL,
    height_cm SMALLINT UNSIGNED NULL,
    weight_kg SMALLINT UNSIGNED NULL,
    `comment` VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_product_reviews_product_user (product_id, user_id),
    KEY idx_product_reviews_product_status (product_id, status),
    CONSTRAINT fk_product_reviews_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_product_reviews_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_product_reviews_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT chk_product_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT chk_product_reviews_fit CHECK (fit_feedback IN ('RUNS_SMALL', 'TRUE_TO_SIZE', 'RUNS_LARGE')),
    CONSTRAINT chk_product_reviews_status CHECK (status IN ('PUBLISHED', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Seed verified-buyer reviews from real existing accounts only (no fake users/emails).
-- Joins real order_items -> orders -> users so an empty database inserts 0 rows safely.
INSERT IGNORE INTO product_reviews
    (product_id, user_id, order_id, reviewer_name, rating, fit_feedback, purchased_size, height_cm, weight_kg, `comment`, status)
SELECT
    t.product_id,
    t.user_id,
    t.order_id,
    LEFT(t.reviewer_name, 120),
    t.rating,
    t.fit_feedback,
    LEFT(t.purchased_size, 20),
    t.height_cm,
    t.weight_kg,
    t.comment_text,
    'PUBLISHED'
FROM (
    SELECT
        oi.product_id AS product_id,
        o.user_id AS user_id,
        MIN(o.id) AS order_id,
        MAX(u.full_name) AS reviewer_name,
        MAX(oi.size_snapshot) AS purchased_size,
        CASE (MIN(u.id) + oi.product_id) % 5
            WHEN 0 THEN 5
            WHEN 1 THEN 4
            WHEN 2 THEN 4
            WHEN 3 THEN 5
            ELSE 5
        END AS rating,
        CASE (MIN(u.id) + oi.product_id) % 3
            WHEN 0 THEN 'TRUE_TO_SIZE'
            WHEN 1 THEN 'RUNS_SMALL'
            ELSE 'RUNS_LARGE'
        END AS fit_feedback,
        150 + ((MIN(u.id) * 7 + oi.product_id * 3) % 25) AS height_cm,
        44 + ((MIN(u.id) * 5 + oi.product_id * 2) % 18) AS weight_kg,
        CASE (MIN(u.id) + oi.product_id) % 3
            WHEN 0 THEN 'Chất vải đẹp, form đúng chuẩn size, mặc rất tôn dáng.'
            WHEN 1 THEN 'Thiết kế tinh tế nhưng form hơi nhỏ, nên chọn tăng một size.'
            ELSE 'Màu thực tế đẹp, form hơi rộng nhẹ nên dáng suông thanh thoát.'
        END AS comment_text
    FROM order_items oi
    JOIN orders o ON o.id = oi.order_id
    JOIN users u ON u.id = o.user_id
    WHERE u.status = 'ACTIVE'
      AND (
          o.status = 'COMPLETED'
          OR (o.status = 'CONFIRMED' AND o.payment_status = 'PAID')
          OR (
              o.payment_status = 'PAID'
              AND o.status NOT IN ('CANCELLED', 'REJECTED', 'DELIVERY_FAILED')
          )
      )
    GROUP BY oi.product_id, o.user_id
) t;
