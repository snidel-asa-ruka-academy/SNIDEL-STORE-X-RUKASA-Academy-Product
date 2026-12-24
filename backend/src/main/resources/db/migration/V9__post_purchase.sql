-- V9__post_purchase.sql — Exchange size / return / defect requests
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS return_requests (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id BIGINT UNSIGNED NOT NULL,
    order_code VARCHAR(32) NOT NULL,
    order_item_id BIGINT UNSIGNED NULL,
    product_name VARCHAR(200) NOT NULL,
    current_size VARCHAR(20) NULL,
    requested_type VARCHAR(20) NOT NULL,
    requested_size VARCHAR(20) NULL,
    reason VARCHAR(1000) NOT NULL,
    contact_email VARCHAR(255) NULL,
    contact_phone VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    admin_note VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_return_requests_order (order_id),
    KEY idx_return_requests_status (status),
    KEY idx_return_requests_order_code (order_code),
    CONSTRAINT fk_return_requests_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_return_requests_order_item FOREIGN KEY (order_item_id) REFERENCES order_items (id),
    CONSTRAINT chk_return_requests_type CHECK (requested_type IN ('EXCHANGE_SIZE', 'RETURN_REFUND', 'DEFECT_REPORT')),
    CONSTRAINT chk_return_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
