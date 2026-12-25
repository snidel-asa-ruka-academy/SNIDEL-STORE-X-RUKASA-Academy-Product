-- V14__return_evidence_image.sql — Return request evidence image URL
-- MySQL 8 / TiDB compatible, idempotent.

-- Add return_requests.evidence_image_url idempotently (MySQL 8 has no ADD COLUMN IF NOT EXISTS).
SET @return_requests_evidence_image_column_exists := (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'return_requests'
      AND COLUMN_NAME = 'evidence_image_url'
);

SET @return_requests_evidence_image_column_ddl := IF(
    @return_requests_evidence_image_column_exists = 0,
    'ALTER TABLE return_requests ADD COLUMN evidence_image_url VARCHAR(500) NULL AFTER admin_note',
    'SELECT 1'
);

PREPARE return_requests_evidence_image_column_stmt FROM @return_requests_evidence_image_column_ddl;
EXECUTE return_requests_evidence_image_column_stmt;
DEALLOCATE PREPARE return_requests_evidence_image_column_stmt;
