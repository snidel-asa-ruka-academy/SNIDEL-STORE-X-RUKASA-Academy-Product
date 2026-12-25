-- V31__bespoke_hemming.sql — Bespoke Hemming based on Height-to-Hem (F09)
-- MySQL 8 / TiDB compatible, idempotent.

SET @p_he := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND COLUMN_NAME = 'hemming_eligible');
SET @ddl1 := IF(@p_he = 0, 'ALTER TABLE products ADD COLUMN hemming_eligible TINYINT(1) NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE p1 FROM @ddl1; EXECUTE p1; DEALLOCATE PREPARE p1;

UPDATE products p
JOIN categories c ON c.id = p.category_id
SET p.hemming_eligible = 1
WHERE c.slug IN ('dresses', 'skirts', 'bottoms');

SET @ci_hem := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart_items' AND COLUMN_NAME = 'hemming_cm');
SET @ddl2 := IF(@ci_hem = 0, 'ALTER TABLE cart_items ADD COLUMN hemming_cm INT NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE p2 FROM @ddl2; EXECUTE p2; DEALLOCATE PREPARE p2;

-- Replace unique key safely (create standalone cart_id index first so FK stays indexed).
SET @ci_idx := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart_items' AND INDEX_NAME = 'idx_cart_items_cart');
SET @ddl3 := IF(@ci_idx = 0, 'ALTER TABLE cart_items ADD KEY idx_cart_items_cart (cart_id)', 'SELECT 1');
PREPARE p3 FROM @ddl3; EXECUTE p3; DEALLOCATE PREPARE p3;

SET @ci_old_uk := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart_items' AND INDEX_NAME = 'uk_cart_items_cart_variant');
SET @ddl4 := IF(@ci_old_uk > 0, 'ALTER TABLE cart_items DROP INDEX uk_cart_items_cart_variant', 'SELECT 1');
PREPARE p4 FROM @ddl4; EXECUTE p4; DEALLOCATE PREPARE p4;

SET @ci_new_uk := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cart_items' AND INDEX_NAME = 'uk_cart_items_cart_var_hem');
SET @ddl5 := IF(@ci_new_uk = 0, 'ALTER TABLE cart_items ADD UNIQUE KEY uk_cart_items_cart_var_hem (cart_id, variant_id, hemming_cm)', 'SELECT 1');
PREPARE p5 FROM @ddl5; EXECUTE p5; DEALLOCATE PREPARE p5;

SET @oi_hem := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_items' AND COLUMN_NAME = 'hemming_cm');
SET @ddl6 := IF(@oi_hem = 0, 'ALTER TABLE order_items ADD COLUMN hemming_cm INT NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE p6 FROM @ddl6; EXECUTE p6; DEALLOCATE PREPARE p6;

SET @oi_an := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_items' AND COLUMN_NAME = 'alteration_note');
SET @ddl7 := IF(@oi_an = 0, 'ALTER TABLE order_items ADD COLUMN alteration_note VARCHAR(120) NULL', 'SELECT 1');
PREPARE p7 FROM @ddl7; EXECUTE p7; DEALLOCATE PREPARE p7;
