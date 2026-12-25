-- V34__editorial_cms.sql — Dynamic Editorial CMS blocks (F16)
-- MySQL 8 / TiDB compatible, idempotent.

CREATE TABLE IF NOT EXISTS editorial_blocks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    block_key VARCHAR(64) NOT NULL,
    title VARCHAR(160) NOT NULL,
    payload_json JSON NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    updated_by BIGINT UNSIGNED NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_eb_key (block_key),
    CONSTRAINT fk_eb_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO editorial_blocks (block_key, title, payload_json, active)
VALUES
    ('DROP_COUNTDOWN', 'Đếm ngược đợt mở bán tiếp theo',
     '{"editionLabel":"1201 · HOLIDAY","headline":"Mở bán Chủ nhật 20:00 ICT","rollingWeeklyFallback":true,"ctaLabel":"Khám phá ngay","ctaHref":"/shop"}', 1),
    ('ANNOUNCEMENT_BAR', 'Thanh thông báo đầu trang',
     '{"text":"Freeship toàn quốc cho đơn từ 2.000.000₫ · Tích điểm SNIDEL Club","href":"/shop","visible":true}', 1),
    ('CONTACT_SHOWROOMS', 'Thông tin boutique & chăm sóc khách hàng',
     '{"isPlaceholder":true,"hotline":"(Chưa công bố)","email":"care@snidel.example","hours":"10:00 – 21:00","showrooms":[{"city":"TP. Hồ Chí Minh","name":"SNIDEL Boutique TP.HCM (Demo)","address":"Quận 1, TP. Hồ Chí Minh (địa chỉ mẫu)","hours":"10:00 – 21:00"},{"city":"Hà Nội","name":"SNIDEL Boutique Hà Nội (Demo)","address":"Hoàn Kiếm, Hà Nội (địa chỉ mẫu)","hours":"10:00 – 21:00"}]}', 1),
    ('HOME_HERO', 'Hero trang chủ',
     '{"eyebrow":"SNIDEL × ASA & RUKA","title":"Quiet Luxury · Tokyo Atelier","subtitle":"Ấn bản giới hạn 1023 & 1201","ctaLabel":"Khám phá bộ sưu tập","ctaHref":"/shop"}', 1),
    ('LOOKBOOK_HOTSPOTS', 'Hotspot trên trang Lookbook',
     '{"editions":{}}', 1);
