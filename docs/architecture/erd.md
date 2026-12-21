# ERD — SNIDEL × ASA & RUKA Store (MySQL 8+ / MariaDB Compatible — Gói A: 14 bảng)

> **Engine & Charset:** `InnoDB`, `DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci`  
> **Tiền tệ:** `DECIMAL(12,0)` (VND, không dùng `FLOAT`/`DOUBLE`).  
> **Thời gian & Timezone:** `DATETIME` lưu **UTC**. MySQL bắt buộc cấu hình session `time_zone = '+00:00'` (JDBC `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`) và `spring.jpa.properties.hibernate.jdbc.time_zone=UTC` để `CURRENT_TIMESTAMP` và `NOW()` luôn khớp UTC khi so sánh `payment_expires_at`. FE tự chuyển sang `Asia/Ho_Chi_Minh`.  
> **Quy tắc SQL MySQL 8+ (`V1__init.sql`):**
> - Mọi `CHECK` tham chiếu nhiều cột (ví dụ `total_amount = subtotal + shipping_fee - discount_amount`, `line_total = unit_price * quantity`, `compare_at_price IS NULL OR compare_at_price >= price`, `chk_orders_identity`) **bắt buộc** viết ở mức bảng (`CONSTRAINT chk_... CHECK (...)` cuối `CREATE TABLE`) để tránh lỗi `ERROR 3813` trên MySQL 8.0.16+.
> - Mọi cột `UNIQUE` cho phép thiếu giá trị (`provider_transaction_id`, `merchant_request_id`, `tracking_code`, `idempotency_key`) **bắt buộc** chuẩn hóa chuỗi rỗng/khoảng trắng `"" -> NULL` ở tầng Service/DTO trước khi lưu để tránh lỗi `Duplicate entry ''`.
> **Ghi chú ranh giới JPA vs DB (`BE-DB-RULES.md` §3.2 & §5.7):** Ở tầng Database, các bảng vẫn khai báo đầy đủ `FOREIGN KEY` để đảm bảo toàn vẹn tham chiếu (ACID). Ở tầng JPA/Java, các entity **không** dùng `@ManyToOne` xuyên module mà chỉ giữ scalar ID (`Long userId`, `Long variantId`, `Long orderId`).

---

## 1. Sơ đồ ERD tổng thể (14 bảng)

```mermaid
erDiagram
    users ||--o{ user_addresses : "has"
    users ||--o| carts : "owns"
    users ||--o{ orders : "places"
    users ||--o{ order_status_history : "acts"
    users ||--o{ notifications : "receives"

    categories ||--o{ products : "contains"
    products ||--o{ product_variants : "has"
    products ||--o{ product_images : "has"

    carts ||--o{ cart_items : "contains"
    product_variants ||--o{ cart_items : "referenced_by"

    orders ||--o{ order_items : "contains"
    orders ||--o{ order_status_history : "tracks"
    orders ||--o{ shipments : "shipped_via"
    orders ||--o{ payment_transactions : "paid_via"

    products ||--o{ order_items : "snapshot_of"
    product_variants ||--o{ order_items : "snapshot_of"
    payment_transactions ||--o{ payment_transactions : "refunds"

    users {
        bigint_unsigned id PK
        varchar firebase_uid UK
        varchar email UK
        varchar full_name
        varchar phone
        varchar avatar_url
        varchar password_hash
        varchar role
        varchar status
        datetime created_at
        datetime updated_at
    }

    user_addresses {
        bigint_unsigned id PK
        bigint_unsigned user_id FK
        varchar recipient_name
        varchar phone
        varchar province
        varchar district
        varchar ward
        varchar street_line
        tinyint is_default
        datetime created_at
        datetime updated_at
    }

    categories {
        bigint_unsigned id PK
        varchar name
        varchar slug UK
        text description
        int display_order
        varchar status
        datetime created_at
        datetime updated_at
    }

    products {
        bigint_unsigned id PK
        bigint_unsigned category_id FK
        varchar name
        varchar slug UK
        varchar edition_code
        varchar edit_label
        text description
        text styling_note
        decimal base_price
        varchar status
        datetime created_at
        datetime updated_at
        datetime deleted_at
    }

    product_variants {
        bigint_unsigned id PK
        bigint_unsigned product_id FK
        varchar sku UK
        varchar color_name
        varchar color_hex
        varchar size
        decimal price
        decimal compare_at_price
        int_unsigned stock
        varchar status
        bigint version
        datetime created_at
        datetime updated_at
    }

    product_images {
        bigint_unsigned id PK
        bigint_unsigned product_id FK
        varchar color_name
        varchar image_url
        varchar alt_text
        tinyint is_primary
        int display_order
        datetime created_at
    }

    carts {
        bigint_unsigned id PK
        bigint_unsigned user_id FK
        datetime created_at
        datetime updated_at
    }

    cart_items {
        bigint_unsigned id PK
        bigint_unsigned cart_id FK
        bigint_unsigned variant_id FK
        int_unsigned quantity
        datetime created_at
        datetime updated_at
    }

    orders {
        bigint_unsigned id PK
        varchar order_code UK
        bigint_unsigned user_id FK
        varchar guest_email
        varchar guest_phone
        varchar status
        varchar payment_method
        varchar payment_status
        datetime payment_expires_at
        decimal subtotal
        decimal shipping_fee
        decimal discount_amount
        decimal total_amount
        varchar recipient_name
        varchar recipient_phone
        varchar shipping_address_snapshot
        varchar note
        varchar cancel_reason
        varchar cancelled_by
        varchar idempotency_key
        bigint version
        datetime created_at
        datetime updated_at
    }

    order_items {
        bigint_unsigned id PK
        bigint_unsigned order_id FK
        bigint_unsigned product_id FK
        bigint_unsigned variant_id FK
        varchar product_name_snapshot
        varchar sku_snapshot
        varchar color_snapshot
        varchar size_snapshot
        varchar image_url_snapshot
        decimal unit_price
        int_unsigned quantity
        decimal line_total
    }

    order_status_history {
        bigint_unsigned id PK
        bigint_unsigned order_id FK
        varchar from_status
        varchar to_status
        varchar actor_type
        bigint_unsigned actor_user_id FK
        varchar reason
        datetime created_at
    }

    shipments {
        bigint_unsigned id PK
        bigint_unsigned order_id FK
        varchar carrier
        varchar tracking_code
        varchar status
        decimal shipping_fee_actual
        decimal cod_amount
        datetime cod_collected_at
        datetime cod_remitted_at
        datetime shipped_at
        datetime delivered_at
        datetime created_at
        datetime updated_at
    }

    payment_transactions {
        bigint_unsigned id PK
        bigint_unsigned order_id FK
        varchar order_code
        varchar provider
        varchar type
        varchar merchant_request_id UK
        varchar provider_transaction_id
        bigint_unsigned related_transaction_id FK
        decimal amount
        varchar currency
        varchar status
        varchar refund_reason
        json raw_payload
        datetime paid_at
        datetime created_at
        datetime updated_at
    }

    notifications {
        bigint_unsigned id PK
        bigint_unsigned user_id FK
        varchar type
        varchar title
        varchar body
        varchar reference_code
        tinyint is_read
        datetime created_at
    }
```

---

## 2. Đặc tả chi tiết từng bảng theo Module

### 2.1 Module `identity`

#### `users`
Lưu thông tin tài khoản nội bộ ánh xạ từ Firebase Auth (`firebase_uid`), phục vụ phân quyền (`CUSTOMER`, `STAFF`, `ADMIN`), khóa tài khoản mềm (`LOCKED`) và gộp đơn guest theo `email` (chỉ khi `email_verified = true` trong Firebase JWT).

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | Khóa chính |
| `firebase_uid` | `VARCHAR(128)` | `NOT NULL`, `UNIQUE (uk_users_firebase_uid)` | Subject (`sub`) trong Firebase JWT |
| `email` | `VARCHAR(255)` | `NOT NULL`, `UNIQUE (uk_users_email)` | Email chuẩn hóa chữ thường (`trim().toLowerCase()`) |
| `full_name` | `VARCHAR(150)` | `NOT NULL` | Tên hiển thị |
| `phone` | `VARCHAR(20)` | `NULL` | Số điện thoại liên hệ |
| `avatar_url` | `VARCHAR(500)` | `NULL` | URL ảnh đại diện |
| `password_hash` | `VARCHAR(255)` | `NULL` | BCrypt hash mật khẩu nội bộ cho `STAFF`/`ADMIN`; `NULL` với tài khoản chỉ dùng Firebase |
| `role` | `VARCHAR(20)` | `NOT NULL DEFAULT 'CUSTOMER'` | `CUSTOMER`, `STAFF`, `ADMIN` |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'ACTIVE'` | `ACTIVE`, `LOCKED` |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `uk_users_firebase_uid (firebase_uid)`, `uk_users_email (email)`, `idx_users_role_status (role, status)`.
- **Migration `V3__staff_local_auth.sql`:** thêm cột `password_hash VARCHAR(255) NULL` (sau `avatar_url`) và seed 2 tài khoản nội bộ `admin@snidel.vn` (`ADMIN`) / `staff@snidel.vn` (`STAFF`) với `firebase_uid` dạng `local:seed-*`. **Không sửa file migration này** sau khi đã chạy trên Railway (tránh lệch Flyway checksum).
- **Quy trình đổi mật khẩu Production:** sau khi deploy Backend mới, đổi ngay mật khẩu seed mặc định bằng `POST /api/v1/staff/auth/change-password` (JWT nội bộ `STAFF`/`ADMIN`), không cập nhật trực tiếp `password_hash` trong DB. Endpoint yêu cầu `currentPassword` + `newPassword` (8–128 ký tự, khác mật khẩu cũ) và trả `204 No Content`.

#### `user_addresses`
Sổ địa chỉ giao hàng của người dùng đã đăng nhập. Cho phép `district` `NULL` để tương thích cấu trúc hành chính 2 cấp mới của Việt Nam.
- **Quy tắc cờ `is_default`:** Do MySQL không có partial unique index, khi đặt địa chỉ mặc định mới, Service phải chạy `UPDATE user_addresses SET is_default = 0 WHERE user_id = :uid` trước khi gán `is_default = 1` trong cùng transaction (khóa dòng `users` khi cần chống race condition).

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `user_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> users(id)` | |
| `recipient_name` | `VARCHAR(150)` | `NOT NULL` | Tên người nhận |
| `phone` | `VARCHAR(20)` | `NOT NULL` | SĐT người nhận |
| `province` | `VARCHAR(100)` | `NOT NULL` | Tỉnh/Thành phố |
| `district` | `VARCHAR(100)` | `NULL` | Quận/Huyện (nullable cho mô hình hành chính 2 cấp) |
| `ward` | `VARCHAR(100)` | `NOT NULL` | Phường/Xã |
| `street_line` | `VARCHAR(255)` | `NOT NULL` | Số nhà, tên đường |
| `is_default` | `TINYINT(1)` | `NOT NULL DEFAULT 0` | Địa chỉ mặc định |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `idx_user_addresses_user_default (user_id, is_default)`.

---

### 2.2 Module `catalog`

#### `categories`
Danh mục sản phẩm (Outerwear, Knitwear, Dresses, Skirts, Accessories...).

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `name` | `VARCHAR(120)` | `NOT NULL` | Tên danh mục |
| `slug` | `VARCHAR(140)` | `NOT NULL`, `UNIQUE (uk_categories_slug)` | Đường dẫn thân thiện |
| `description` | `TEXT` | `NULL` | Mô tả ngắn |
| `display_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'ACTIVE'` | `ACTIVE`, `HIDDEN` |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `uk_categories_slug (slug)`, `idx_categories_status_order (status, display_order)`.

#### `products`
Sản phẩm thời trang (hỗ trợ gắn bộ sưu tập `edition_code` `1023` / `1201` và nhãn `edit_label` `ASA_EDIT` / `RUKA_EDIT` / `DUO_EDIT`).
- **Quy ước giá:** `base_price` là giá hiển thị khởi điểm ("từ ...") trên danh sách; giá bán thực tế lấy từ `product_variants.price`. `CatalogService` tự động tính lại `products.base_price = MIN(price)` của các biến thể `ACTIVE` mỗi khi tạo/sửa/ẩn biến thể.
- **Quy ước Soft Delete & Slug:** Giới hạn độ dài slug gốc tối đa `190` ký tự (cột `VARCHAR(220)`). Khi xóa mềm (`deleted_at` được gán, `status = HIDDEN`), đổi `slug` thành `<slug>__deleted_<id>` trong cùng transaction để có thể tái sử dụng slug gốc mà không vượt `220` ký tự.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `category_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> categories(id)` | |
| `name` | `VARCHAR(200)` | `NOT NULL` | Tên sản phẩm |
| `slug` | `VARCHAR(220)` | `NOT NULL`, `UNIQUE (uk_products_slug)` | |
| `edition_code` | `VARCHAR(16)` | `NULL` | `1023`, `1201` hoặc `NULL` |
| `edit_label` | `VARCHAR(20)` | `NULL` | `ASA_EDIT`, `RUKA_EDIT`, `DUO_EDIT` |
| `description` | `TEXT` | `NULL` | Mô tả chi tiết |
| `styling_note` | `TEXT` | `NULL` | Gợi ý phối đồ |
| `base_price` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (base_price >= 0)` | Giá hiển thị cơ sở ("từ ...", VND) |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'ACTIVE'` | `ACTIVE`, `HIDDEN` |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |
| `deleted_at` | `DATETIME` | `NULL` | Soft delete cho SP từng có đơn |

- **Indexes:** `uk_products_slug (slug)`, `idx_products_cat_status_created (category_id, status, created_at)`, `idx_products_edition_label (edition_code, edit_label, status)`.

#### `product_variants`
Biến thể theo màu × size (quản lý SKU, giá bán thực tế `price`, giá gốc gạch ngang `compare_at_price`, và tồn kho `stock`).
- **Quy tắc đồng thời (Concurrency & Deadlock):**
  - Trừ/hoàn kho dùng câu lệnh nguyên tử và tự tăng `version` để giữ đồng bộ với `@Version` JPA:
    `UPDATE product_variants SET stock = stock - :qty, version = version + 1 WHERE id = :id AND stock >= :qty`
  - Đơn hàng có nhiều sản phẩm phải sắp xếp theo **`variant_id` tăng dần (`ASC`)** trước khi cập nhật tồn kho để tránh deadlock.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `product_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> products(id)` | |
| `sku` | `VARCHAR(64)` | `NOT NULL`, `UNIQUE (uk_variants_sku)` | Mã SKU duy nhất |
| `color_name` | `VARCHAR(60)` | `NOT NULL` | Tên màu (Ivory, Blush, Mocha...) |
| `color_hex` | `VARCHAR(7)` | `NULL` | Mã màu hex `#FAF7F2` |
| `size` | `VARCHAR(16)` | `NOT NULL` | `FREE`, `S`, `M`, `L`... |
| `price` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (price >= 0)` | Giá bán chính thức của biến thể (VND) |
| `compare_at_price` | `DECIMAL(12,0)` | `NULL`, `CHECK (compare_at_price IS NULL OR compare_at_price >= price)` | Giá niêm yết gốc (gạch ngang khi sale) |
| `stock` | `INT UNSIGNED` | `NOT NULL DEFAULT 0`, `CHECK (stock >= 0)` | Tồn kho hiện tại |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'ACTIVE'` | `ACTIVE`, `HIDDEN` |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | JPA `@Version` |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Constraints & Indexes:** `uk_variants_sku (sku)`, `uk_variants_product_color_size (product_id, color_name, size)`, `idx_variants_product_status (product_id, status)`.

#### `product_images`
Ảnh sản phẩm (có thể gắn theo màu `color_name` hoặc ảnh chung). Chỉ lưu URL từ object storage / CDN, không lưu blob trong DB.
- **Quy tắc cờ `is_primary`:** Khi đổi ảnh đại diện mới, Service reset `is_primary = 0` cho các ảnh khác cùng `product_id` trước khi gán `is_primary = 1` trong cùng transaction.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `product_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> products(id)` | |
| `color_name` | `VARCHAR(60)` | `NULL` | Liên kết màu nếu có |
| `image_url` | `VARCHAR(500)` | `NOT NULL` | URL công khai |
| `alt_text` | `VARCHAR(255)` | `NULL` | Văn bản thay thế (a11y) |
| `is_primary` | `TINYINT(1)` | `NOT NULL DEFAULT 0` | Ảnh đại diện |
| `display_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `idx_product_images_product_order (product_id, display_order)`.

---

### 2.3 Module `cart`

#### `carts`
Giỏ hàng gắn 1-1 với tài khoản đăng nhập.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `user_id` | `BIGINT UNSIGNED` | `NOT NULL`, `UNIQUE (uk_carts_user_id)`, `FK -> users(id)` | 1 user = 1 cart |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

#### `cart_items`
Các dòng sản phẩm trong giỏ. Không lưu giá làm nguồn sự thật; giá luôn tính lại từ `catalog` ở server khi xem giỏ và đặt hàng.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `cart_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> carts(id) ON DELETE CASCADE` | |
| `variant_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> product_variants(id)` | |
| `quantity` | `INT UNSIGNED` | `NOT NULL`, `CHECK (quantity > 0)` | Số lượng > 0 |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Constraints & Indexes:** `uk_cart_items_cart_variant (cart_id, variant_id)`.

---

### 2.4 Module `order`

#### `orders`
Đơn hàng (hỗ trợ cả user đăng nhập và **guest checkout** với `user_id = NULL`, `guest_email`, `guest_phone` để gộp khi user đăng ký có `email_verified = true` qua `/api/v1/auth/sync`).
- **Hết hạn thanh toán online & COD:** Với đơn `SEPAY`, đặt `payment_expires_at = created_at + 15..30 phút`. Job định kỳ tự hủy đơn `PENDING` + `UNPAID` quá hạn và hoàn tồn kho. Với đơn `COD` chưa xác nhận quá ngưỡng (mặc định 48 giờ), job định kỳ tự hủy để tránh giữ kho ảo.
- **Sinh `order_code`:** Sinh duy nhất không xung đột khi đồng thời và khó đoán (ví dụ `SO-<YYYY>-<6_CHAR_ID_OR_SEQ>-<4_HEX>` dựa trên `id` sau khi insert + hậu tố ngẫu nhiên 4 ký tự hex), kết hợp rate limit ở endpoint tra cứu guest.
- **Chống đặt trùng:** Hỗ trợ `idempotency_key` (UUID từ FE) qua cặp unique `(user_id, idempotency_key)` và `(guest_email, idempotency_key)`. Ràng buộc mức bảng `chk_orders_identity` bảo đảm đơn không bị "mồ côi" (luôn có `user_id` hoặc đủ cả `guest_email` + `guest_phone`), giúp `uk_orders_guest_idem` hoạt động đúng.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | Khóa chính nội bộ |
| `order_code` | `VARCHAR(32)` | `NOT NULL`, `UNIQUE (uk_orders_code)` | Mã hiển thị sinh ở server (`SO-2026-000123-A4F9`) |
| `user_id` | `BIGINT UNSIGNED` | `NULL`, `FK -> users(id)` | `NULL` nếu guest checkout |
| `guest_email` | `VARCHAR(255)` | `NULL` | Email khách đặt không cần login (lowercase, trim) |
| `guest_phone` | `VARCHAR(20)` | `NULL` | SĐT khách |
| `status` | `VARCHAR(20)` | `NOT NULL` | `PENDING`, `CONFIRMED`, `SHIPPING`, `COMPLETED`, `CANCELLED`, `REJECTED`, `DELIVERY_FAILED` |
| `payment_method` | `VARCHAR(20)` | `NOT NULL` | `COD`, `SEPAY` |
| `payment_status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'UNPAID'` | `UNPAID`, `PAID`, `FAILED`, `PARTIALLY_REFUNDED`, `REFUNDED` |
| `payment_expires_at` | `DATETIME` | `NULL` | Hạn thanh toán đơn online (UTC) |
| `subtotal` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (subtotal >= 0)` | Tổng tiền hàng server tự tính |
| `shipping_fee` | `DECIMAL(12,0)` | `NOT NULL DEFAULT 0`, `CHECK (shipping_fee >= 0)` | Phí vận chuyển |
| `discount_amount` | `DECIMAL(12,0)` | `NOT NULL DEFAULT 0`, `CHECK (discount_amount >= 0)` | Giảm giá (MVP mặc định `0`, mở rộng coupon sau) |
| `total_amount` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (total_amount >= 0)` | Tổng thanh toán cuối cùng |
| `recipient_name` | `VARCHAR(150)` | `NOT NULL` | Snapshot người nhận |
| `recipient_phone` | `VARCHAR(20)` | `NOT NULL` | Snapshot SĐT nhận |
| `shipping_address_snapshot` | `VARCHAR(500)` | `NOT NULL` | Snapshot địa chỉ đầy đủ |
| `note` | `VARCHAR(500)` | `NULL` | Ghi chú của khách |
| `cancel_reason` | `VARCHAR(500)` | `NULL` | Lý do hủy/từ chối/giao thất bại |
| `cancelled_by` | `VARCHAR(20)` | `NULL` | `CUSTOMER`, `STAFF`, `ADMIN`, `SYSTEM` |
| `idempotency_key` | `VARCHAR(64)` | `NULL` | UUID chống bấm đặt 2 lần (`"" -> NULL`) |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | JPA `@Version` |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Table-level Constraints:** `chk_orders_total CHECK (total_amount = subtotal + shipping_fee - discount_amount)`, `chk_orders_identity CHECK (user_id IS NOT NULL OR (guest_email IS NOT NULL AND guest_phone IS NOT NULL))`.
- **Unique & Indexes:** `uk_orders_code (order_code)`, `uk_orders_user_idem (user_id, idempotency_key)`, `uk_orders_guest_idem (guest_email, idempotency_key)`, `idx_orders_user_status_created (user_id, status, created_at)`, `idx_orders_status_created (status, created_at)`, `idx_orders_payment_expiry (status, payment_status, payment_expires_at)`. *(Không cần index riêng cho `guest_email` vì đã là tiền tố của `uk_orders_guest_idem`.)*

#### `order_items`
Chi tiết đơn hàng, **snapshot** toàn bộ tên, SKU, màu, size, ảnh và `unit_price` tại thời điểm đặt hàng để không bị lệch khi giá sản phẩm thay đổi về sau.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `order_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> orders(id) ON DELETE CASCADE` | |
| `product_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> products(id)` | |
| `variant_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> product_variants(id)` | |
| `product_name_snapshot` | `VARCHAR(200)` | `NOT NULL` | Tên SP tại thời điểm đặt |
| `sku_snapshot` | `VARCHAR(64)` | `NOT NULL` | SKU tại thời điểm đặt |
| `color_snapshot` | `VARCHAR(60)` | `NOT NULL` | Màu tại thời điểm đặt |
| `size_snapshot` | `VARCHAR(16)` | `NOT NULL` | Size tại thời điểm đặt |
| `image_url_snapshot` | `VARCHAR(500)` | `NULL` | Ảnh tại thời điểm đặt |
| `unit_price` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (unit_price >= 0)` | Đơn giá tại thời điểm đặt |
| `quantity` | `INT UNSIGNED` | `NOT NULL`, `CHECK (quantity > 0)` | |
| `line_total` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (line_total >= 0)` | `unit_price * quantity` |

- **Table-level Constraints & Indexes:** `chk_order_items_line_total CHECK (line_total = unit_price * quantity)`, `idx_order_items_order (order_id)`.

#### `order_status_history`
Nhật ký kiểm toán (Audit Trail) mọi lần chuyển trạng thái đơn hàng, được ghi tự động trong cùng transaction bởi `OrderStateMachine`.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `order_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> orders(id) ON DELETE CASCADE` | |
| `from_status` | `VARCHAR(20)` | `NULL` | `NULL` khi mới tạo đơn |
| `to_status` | `VARCHAR(20)` | `NOT NULL` | Trạng thái mới |
| `actor_type` | `VARCHAR(20)` | `NOT NULL` | `CUSTOMER`, `STAFF`, `ADMIN`, `SYSTEM`, `PAYMENT` |
| `actor_user_id` | `BIGINT UNSIGNED` | `NULL`, `FK -> users(id) ON DELETE SET NULL` | `NULL` nếu guest hoặc `SYSTEM`/`PAYMENT` |
| `reason` | `VARCHAR(500)` | `NULL` | Ghi chú / lý do chuyển trạng thái |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `idx_osh_order_created (order_id, created_at)`.

#### `shipments`
Thông tin vận đơn giao hàng và đối soát thu hộ COD cho từng đơn hàng (hỗ trợ tách hoặc giao lại nhiều lượt).

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `order_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> orders(id)` | |
| `carrier` | `VARCHAR(40)` | `NOT NULL` | Hãng vận chuyển (`GHN`, `GHTK`, `VIETTEL_POST`, `SELF`...) |
| `tracking_code` | `VARCHAR(64)` | `NULL` | Mã vận đơn từ hãng |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'CREATED'` | `CREATED`, `IN_TRANSIT`, `DELIVERED`, `FAILED`, `RETURNED` |
| `shipping_fee_actual` | `DECIMAL(12,0)` | `NOT NULL DEFAULT 0`, `CHECK (shipping_fee_actual >= 0)` | Phí ship thực tế trả hãng |
| `cod_amount` | `DECIMAL(12,0)` | `NOT NULL DEFAULT 0`, `CHECK (cod_amount >= 0)` | Tiền thu hộ COD |
| `cod_collected_at` | `DATETIME` | `NULL` | Thời điểm shipper thu tiền COD (UTC) |
| `cod_remitted_at` | `DATETIME` | `NULL` | Thời điểm hãng đối soát chuyển tiền về shop (UTC) |
| `shipped_at` | `DATETIME` | `NULL` | Thời điểm bàn giao vận chuyển (UTC) |
| `delivered_at` | `DATETIME` | `NULL` | Thời điểm giao thành công (UTC) |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Constraints & Indexes:** `uk_shipments_carrier_tracking (carrier, tracking_code)`, `idx_shipments_order (order_id)`.

---

### 2.5 Module `payment`

#### `payment_transactions`
Lưu lịch sử khởi tạo thanh toán (`type = PAYMENT`), giao dịch hoàn tiền (`type = REFUND`) và kết quả từ IPN/Webhook. Ràng buộc `UNIQUE (provider, provider_transaction_id)` chống xử lý trùng khi SePay retry webhook; cột `merchant_request_id` đảm bảo mỗi lần khởi tạo/thanh toán lại (`retry`) có `order_invoice_number` duy nhất gửi sang SePay.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `order_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> orders(id)` | |
| `order_code` | `VARCHAR(32)` | `NOT NULL` | Mã đơn hàng gốc (`SO-2026-...`) |
| `provider` | `VARCHAR(20)` | `NOT NULL` | `COD`, `SEPAY` |
| `type` | `VARCHAR(10)` | `NOT NULL DEFAULT 'PAYMENT'` | `PAYMENT`, `REFUND` |
| `merchant_request_id` | `VARCHAR(64)` | `NULL`, `UNIQUE (uk_payment_merchant_req)` | Mã phiên duy nhất gửi sang cổng (vd: `<order_code>-1`, `-2`; `"" -> NULL`) |
| `provider_transaction_id` | `VARCHAR(128)` | `NULL` | Mã giao dịch từ SePay (idempotency key; `"" -> NULL`) |
| `related_transaction_id` | `BIGINT UNSIGNED` | `NULL`, `FK -> payment_transactions(id)` | Tham chiếu giao dịch thu gốc khi `type = REFUND` |
| `amount` | `DECIMAL(12,0)` | `NOT NULL`, `CHECK (amount >= 0)` | Số tiền giao dịch (VND) |
| `currency` | `VARCHAR(8)` | `NOT NULL DEFAULT 'VND'` | `VND` |
| `status` | `VARCHAR(20)` | `NOT NULL` | `INITIATED`, `PENDING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `EXPIRED`, `AMOUNT_MISMATCH` |
| `refund_reason` | `VARCHAR(500)` | `NULL` | Lý do hoàn tiền (nếu `type = REFUND`) |
| `raw_payload` | `JSON` | `NULL` | Payload webhook thô (không chứa secret) |
| `paid_at` | `DATETIME` | `NULL` | Thời điểm thanh toán/hoàn thành công (UTC) |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |
| `updated_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | UTC |

- **Constraints & Indexes:** `uk_payment_merchant_req (merchant_request_id)`, `uk_payment_provider_tx (provider, provider_transaction_id)`, `idx_payment_order (order_id, status)`.

---

### 2.6 Module `notification`

#### `notifications`
Thông báo trong ứng dụng cho người dùng (tạo bất đồng bộ sau commit từ domain events).
- **Lưu ý bắt buộc cho đơn Guest:** `user_id` là `NOT NULL`, vì vậy listener xử lý event (`OrderPlacedEvent`, `OrderStatusChangedEvent`...) **bắt buộc** kiểm tra `if (event.userId() == null)` để bỏ qua tạo bản ghi in-app cho đơn Guest (chỉ gửi email), tránh lỗi ràng buộc DB.

| Cột | Kiểu dữ liệu | Ràng buộc | Ghi chú |
|---|---|---|---|
| `id` | `BIGINT UNSIGNED` | `PK AUTO_INCREMENT` | |
| `user_id` | `BIGINT UNSIGNED` | `NOT NULL`, `FK -> users(id)` | |
| `type` | `VARCHAR(40)` | `NOT NULL` | `ORDER_PLACED`, `ORDER_CONFIRMED`, `ORDER_SHIPPING`, `ORDER_COMPLETED`, `ORDER_CANCELLED`, `ORDER_REJECTED`, `DELIVERY_FAILED`, `PAYMENT_SUCCEEDED`, `PAYMENT_FAILED` |
| `title` | `VARCHAR(200)` | `NOT NULL` | Tiêu đề tiếng Việt |
| `body` | `VARCHAR(1000)` | `NOT NULL` | Nội dung tiếng Việt |
| `reference_code` | `VARCHAR(64)` | `NULL` | Mã tham chiếu (vd: `SO-2026-000123`) |
| `is_read` | `TINYINT(1)` | `NOT NULL DEFAULT 0` | Đã đọc / chưa đọc |
| `created_at` | `DATETIME` | `NOT NULL DEFAULT CURRENT_TIMESTAMP` | UTC |

- **Indexes:** `idx_notifications_user_read_created (user_id, is_read, created_at)`.
