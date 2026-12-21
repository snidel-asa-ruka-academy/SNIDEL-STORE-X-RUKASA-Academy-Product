# ADR-0004: Cơ sở dữ liệu MySQL + Flyway và Chiến lược Hosting Free-Tier

- **Trạng thái:** Đã chốt (2026-12-13)
- **Liên quan:** `BE-DB-RULES.md` §1, §5.7, §7; `doc.md` §8

## Bối cảnh
Dự án yêu cầu deploy thật Backend + Database với chi phí **Free trước** nhưng vẫn phải đảm bảo toàn vẹn dữ liệu quan hệ (ACID, Foreign Key, trừ tồn kho nguyên tử) và có số liệu đo lường thực tế (cold start, RPS, p95/p99, uptime) cho các môn học.

## Quyết định
1. **Cơ sở dữ liệu:** Dùng **MySQL 8+ (InnoDB, `utf8mb4_unicode_ci`)**, giữ cú pháp SQL tương thích MariaDB. Tiền tệ dùng `DECIMAL(12,0)`, thời gian dùng `DATETIME` **UTC** (cấu hình bắt buộc session `time_zone = '+00:00'`, JDBC `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true` và `hibernate.jdbc.time_zone=UTC`). Mọi ràng buộc `CHECK` đa cột viết ở mức bảng (`CONSTRAINT chk_... CHECK (...)`) để tránh `ERROR 3813` trên MySQL 8; mọi chuỗi rỗng `""` ở cột `UNIQUE` nullable chuẩn hóa thành `NULL` ở tầng Service.
2. **Schema Migration:** Quản lý 100% bằng **Flyway** (`db/migration/V1__init.sql`...). Môi trường `prod` bắt buộc `spring.jpa.hibernate.ddl-auto=validate`; dữ liệu seed tách riêng không chạy vào `prod`.
3. **Hosting Free-Tier giai đoạn đầu:**
   - **Backend (Docker container):** Deploy trên **Render** (free web service) hoặc **Railway** (free trial/hobby). Container cấu hình `-XX:MaxRAMPercentage=70` để phù hợp RAM nhỏ (~512 MB) và không chạy job nặng lúc `@PostConstruct` để giảm cold start.
   - **MySQL Managed:** Chọn nhà cung cấp có gói free (ví dụ **TiDB Cloud Starter** hoặc **Railway MySQL** / **Aiven** tùy hạn mức thực tế tại thời điểm deploy). Khi triển khai, bắt buộc kiểm tra `FOREIGN KEY` và `@Transactional` hoạt động đúng trên host đã chọn (lưu ý một số DB tương thích MySQL có giới hạn FK nếu không bật).
4. **Đo lường bắt buộc (`docs/metrics/`):** Đo cold start sau khi ngủ, thời gian khởi động JVM, RAM container, k6 ở 10/50/100 VU và UptimeRobot ≥ 7 ngày để làm căn cứ nâng cấp hoặc giữ free-tier.

## Phương án thay thế đã cân nhắc
- **Dùng SQLite / H2 file:** Không phù hợp deploy container stateless và không phản ánh đúng lock/transaction của MySQL thật.
- **Thuê VPS / gói trả phí ngay:** Chưa cần thiết ở giai đoạn phát triển MVP; sẽ đánh giá lại dựa trên số liệu cold start đo được.

## Hệ quả
- **Tích cực:** Chi phí 0 đồng trong giai đoạn phát triển và kiểm thử; schema được kiểm soát chặt theo phiên bản qua Flyway.
- **Đánh đổi:** Free-tier BE (đặc biệt Render) sẽ bị sleep sau thời gian không có traffic dẫn đến cold start cao ở request đầu tiên — cần đo đạc minh bạch và ghi nhận vào báo cáo `docs/metrics/`.

## Cập nhật triển khai (2026-12-21)
- Do Railway Trial sắp hết hạn (1 ngày) và Aiven MySQL free đã ngừng cung cấp, Backend & Database production được chuyển sang combo **$0 không cần thẻ tín dụng**:
  - **Backend Docker:** Render Free Web Service (`https://snidel-store-api.onrender.com`, Singapore, 512 MB RAM, 750h/tháng) với JVM `-XX:MaxRAMPercentage=52.0 -XX:MaxMetaspaceSize=128m -Xss256k`, Hikari pool `max=5 / min=1 / keepalive=120s`, và `server.forward-headers-strategy=framework`.
  - **Database:** TiDB Cloud Starter (`snidel-store`, AWS Singapore `ap-southeast-1`, TiDB v8.5.3 MySQL 8 compatible, TLS `sslMode=VERIFY_IDENTITY`, 5 GiB / 50M RUs free). Flyway (`V1`, `V2` seed, `V3`) và Hibernate `ddl-auto: validate` chạy sạch; lưu ý `tidb_enable_check_constraint` mặc định tắt trên cluster Starter.
  - **Keepalive & Metrics:** UptimeRobot Free ping `GET /actuator/health` định kỳ dưới 15 phút để tránh sleep và thu thập số liệu Uptime ≥ 7 ngày.
