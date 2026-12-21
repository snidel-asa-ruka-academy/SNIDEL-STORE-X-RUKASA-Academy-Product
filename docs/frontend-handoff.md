# Tài liệu Bàn giao Backend → Frontend — SNIDEL × ASA & RUKA Store

> **Trạng thái Backend:** Đã hoàn thiện **Slices 1 → 6** + **Staff Auth nội bộ (`V3`) + Hardening Cụm 1** (đủ 8/8 module, **49 API operations / 39 paths** trên `openapi.yaml`, 14/14 bảng MySQL 8.4.9 + `users.password_hash`, **88+ Maven tests PASS**, **13/13 live E2E Postman Studio checks PASS**).
> **Ngày cập nhật:** `2026-12-21`

---

## 1. Thông tin kết nối & Tài liệu gốc

| Hạng mục | Giá trị |
|---|---|
| **Base URL (Local Dev)** | `http://localhost:8080` |
| **Health Check** | `GET http://localhost:8080/actuator/health` → `200 {"status":"UP"}` |
| **CORS mặc định (`CORS_ORIGINS`)** | `http://localhost:5173,http://localhost:8081` *(cần thêm origin khác thì set env `CORS_ORIGINS` ở BE)* |
| **Hợp đồng API chính thức** | `openapi.yaml` (OpenAPI 3.1.0 — nguồn sự thật cho TypeScript types / API client) |
| **Postman Collection v2.1** | `docs/postman/snidel-store-all-apis.postman_collection.json` + `docs/postman/snidel-store-local.postman_environment.json` |
| **Tiến độ chung** | `docs/pm/snidel-store-checklist.xlsx` & `docs/progress-ledger.md` |
| **Lưu ý ranh giới repo** | App bán hàng FE đặt tại thư mục mới (vd `store-app/`), **không chỉnh sửa** repo landing `snidel-asa-ruka/`. |

### Khởi động Backend ở máy Local (Windows PowerShell)
Đảm bảo service `MySQL84` đang chạy trên cổng `3306` (database `snidel_store`), sau đó chạy:
```powershell
cd d:\Study\Project\backend
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:DB_PASSWORD = 'sapassword'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

---

## 2. Quy ước dữ liệu & Xử lý lỗi (Bắt buộc)

1. **Tiền tệ (VND):**
   - Tất cả giá trị tiền (`basePrice`, `price`, `compareAtPrice`, `unitPrice`, `lineTotal`, `subtotal`, `shippingFee`, `discountAmount`, `totalAmount`, `amount`) đều là **số nguyên VND**.
   - **Server tự tính 100%** giá giỏ hàng, phí vận chuyển và tổng đơn (FE tuyệt đối không gửi giá lên):
     - `subtotal >= 2.000.000 VND` → `shippingFee = 0` (miễn phí vận chuyển).
     - `subtotal < 2.000.000 VND` → `shippingFee = 30.000 VND`.
     - `totalAmount = subtotal + shippingFee - discountAmount`.
2. **Thời gian:**
   - Toàn bộ timestamp trả về định dạng **ISO-8601 UTC** (kết thúc bằng `Z`, vd `2026-12-13T08:00:00Z`).
   - FE tự định dạng sang múi giờ Việt Nam (`Asia/Ho_Chi_Minh`) khi hiển thị.
3. **Phân trang (`PageResponse<T>`):**
   ```json
   {
     "items": [],
     "meta": {
       "page": 0,
       "size": 12,
       "totalElements": 4,
       "totalPages": 1,
       "hasNext": false
     }
   }
   ```
   *(Trang bắt đầu từ `page = 0`.)*
4. **Định dạng lỗi chuẩn RFC 9457 (`ProblemDetail`):**
   - `Content-Type: application/problem+json`
   - `detail` luôn là **tiếng Việt** thân thiện, FE có thể hiển thị trực tiếp lên Toast/Alert, và map `field` vào lỗi từng ô input:
   ```json
   {
     "type": "about:blank",
     "title": "Dữ liệu không hợp lệ",
     "status": 400,
     "detail": "Số lượng phải từ 1 đến 20.",
     "instance": "/api/v1/cart/items",
     "code": "VALIDATION_ERROR",
     "field": "quantity"
   }
   ```

### Bảng mã lỗi HTTP & `code` FE cần bắt
| HTTP | `code` tiêu biểu | Hành động khuyến nghị ở FE |
|---|---|---|
| `400` | `VALIDATION_ERROR`, `CART_MAX_QUANTITY_EXCEEDED`, `EMPTY_CART`, `SHIPPING_ADDRESS_REQUIRED` | Hiện lỗi ngay dưới `field` (nếu có) hoặc Toast `detail`. |
| `401` | `UNAUTHORIZED` | Token thiếu hoặc hết hạn → gọi Firebase `user.getIdToken(true)` làm mới token rồi retry 1 lần; nếu vẫn 401 → điều hướng đăng nhập. |
| `403` | `FORBIDDEN` | Không đủ quyền (`CUSTOMER` vào `/admin`, `STAFF` vào `/admin/users`) → hiện trang 403 / quay về trang chủ. |
| `404` | `PRODUCT_NOT_FOUND`, `CART_ITEM_NOT_FOUND`, `ORDER_NOT_FOUND`, `ADDRESS_NOT_FOUND`, `NOTIFICATION_NOT_FOUND` | Hiện màn hình "Không tìm thấy" hoặc làm mới danh sách. |
| `409` | `OUT_OF_STOCK`, `VARIANT_UNAVAILABLE`, `IDEMPOTENCY_CONFLICT`, `INVALID_ORDER_TRANSITION`, `SHIPMENT_NOT_RETURNED`, `PAYMENT_SESSION_EXPIRED`, `REFUND_EXCEEDS_PAID` | Hiện cảnh báo `detail` + refetch lại giỏ hàng / chi tiết sản phẩm / đơn hàng. |
| `423` | `ACCOUNT_LOCKED` | Tài khoản bị khóa mềm → đăng xuất và hiện thông báo liên hệ hỗ trợ. Áp dụng cho mọi request đã xác thực (cả Firebase lẫn JWT nội bộ `STAFF`/`ADMIN`). |
| `429` | `RATE_LIMITED` | Quá nhiều lần đăng nhập thất bại (10 lần / 15 phút theo IP + email) → hiển thị thông báo chờ và đọc header `Retry-After` (giây). |

---

## 3. Xác thực Firebase Auth (Cách B) & Phân quyền RBAC

Backend **không cấp JWT riêng**, mà xác thực trực tiếp **Firebase ID Token** qua Google JWKS và ánh xạ sang bảng `users` trong MySQL.

### Cấu hình Firebase Web App (Project `snidel-asa-ruka-store-f5174`)
- Đã bật sẵn: **Email/Password** và **Google Sign-In**.
- Biến môi trường FE nên cấu hình trong `.env.local` *(không commit key thật lên Git)*:
  - `EXPO_PUBLIC_API_BASE_URL=http://localhost:8080`
  - `EXPO_PUBLIC_FIREBASE_PROJECT_ID=snidel-asa-ruka-store-f5174`
  - `EXPO_PUBLIC_FIREBASE_AUTH_DOMAIN=snidel-asa-ruka-store-f5174.firebaseapp.com`
  - `EXPO_PUBLIC_FIREBASE_APP_ID=1:264405696659:web:d44217b722065199658d66`
  - `EXPO_PUBLIC_FIREBASE_API_KEY=<lấy từ lệnh firebase apps:sdkconfig WEB hoặc Firebase Console>`

### Quy trình đăng nhập chuẩn (Bắt buộc)
1. Người dùng đăng ký / đăng nhập trên FE bằng **Firebase Auth SDK** (Email/Password hoặc Google Sign-In).
2. FE lấy ID Token: `const token = await user.getIdToken();` và gắn vào header mọi API cần đăng nhập:
   ```http
   Authorization: Bearer <firebase_id_token>
   ```
3. **BẮT BUỘC gọi ngay `POST /api/v1/auth/sync`** (có thể truyền `{ fullName, phone }` tùy chọn) sau khi đăng nhập/đăng ký thành công:
   - BE tự tạo/cập nhật bản ghi trong bảng `users` (MySQL).
   - Nếu `email_verified == true` trong Firebase JWT, BE tự động **gộp các đơn Guest cũ cùng email** về tài khoản này.
   - Response trả về `UserProfile` gồm `role` (`CUSTOMER` | `STAFF` | `ADMIN`) và `status` (`ACTIVE` | `LOCKED`) — FE dùng `role` này để bật/ẩn menu quản trị.
4. Firebase ID Token có hạn **1 giờ** — trong HTTP interceptor, luôn dùng `await auth.currentUser?.getIdToken()` (SDK tự refresh khi sắp hết hạn).
5. **Quên mật khẩu & Đăng xuất (`UC010`, `UC024`):** Xử lý trực tiếp bằng Firebase Client SDK (`sendPasswordResetEmail`, `signOut`).

### Xác thực nội bộ cho `STAFF` / `ADMIN` (Admin Portal `snidel-admin-web`)

Ngoài Firebase, Backend cấp **JWT nội bộ (HS256)** cho tài khoản `STAFF`/`ADMIN` lưu mật khẩu BCrypt ở `users.password_hash` (migration `V3__staff_local_auth.sql`).

| Method | Endpoint | Auth | Request | Response |
|---|---|---|---|---|
| `POST` | `/api/v1/staff/auth/login` | Public | `{ email, password }` | `200 StaffLoginResponse` (`accessToken`, `expiresAt`, `user`) · `400 VALIDATION_ERROR` · `401 INVALID_CREDENTIALS` · `403 STAFF_ONLY` · `423 ACCOUNT_LOCKED` · `429 RATE_LIMITED` + header `Retry-After` |
| `POST` | `/api/v1/staff/auth/change-password` | `STAFF` / `ADMIN` (Bearer JWT nội bộ) | `{ currentPassword, newPassword }` (`newPassword` 8–128 ký tự) | `204 No Content` · `400 INVALID_CURRENT_PASSWORD` (`field: currentPassword`) / `PASSWORD_UNCHANGED` (`field: newPassword`) / `VALIDATION_ERROR` · `401` · `403` · `423 ACCOUNT_LOCKED` |

- Gửi `Authorization: Bearer <accessToken>` cho các endpoint `/api/v1/admin/**`; `STAFF` không gọi được `/api/v1/admin/users/**` (`403`).
- Sai `currentPassword` trả `400` (không phải `401`) để FE không hiểu nhầm hết hạn phiên.
- Rate limit login: tối đa **10 lần thất bại trong 15 phút** theo khóa `(clientIp, normalizedEmail)`; vượt ngưỡng → `429 RATE_LIMITED` + `Retry-After` (giây). Đăng nhập thành công xóa bộ đếm.
- Sau khi đổi mật khẩu thành công (`204`), FE có thể giữ phiên hiện tại hoặc yêu cầu đăng nhập lại bằng mật khẩu mới.

---

## 4. Danh sách đầy đủ các API Endpoints (39 paths)

### A. Public — Health & Catalog (Không cần Token)
| Method | Endpoint | Status | Ghi chú cho FE |
|---|---|---|---|
| `GET` | `/actuator/health` | `200` | Kiểm tra server UP |
| `GET` | `/api/v1/categories` | `200` | Danh mục `ACTIVE`, sắp xếp theo `displayOrder` |
| `GET` | `/api/v1/products` | `200` | Query: `q`, `categorySlug`, `editionCode` (`1023`\|`1201`), `editLabel` (`ASA_EDIT`\|`RUKA_EDIT`\|`DUO_EDIT`), `minPrice`, `maxPrice`, `page`, `size`, `sort` (`createdAt,desc`\|`price,asc`\|`price,desc`) |
| `GET` | `/api/v1/products/{slug}` | `200` | Chi tiết sản phẩm kèm toàn bộ `variants` (màu, hex, size, giá, `compareAtPrice`, `stock`) & `images` |

### B. Identity & Sổ địa chỉ (Yêu cầu `Bearer JWT`)
| Method | Endpoint | Status | Ghi chú cho FE |
|---|---|---|---|
| `POST` | `/api/v1/auth/sync` | `200` | Gọi ngay sau Firebase sign-in/sign-up; trả `UserProfile` (`role`, `status`) |
| `GET` | `/api/v1/me` | `200` | Hồ sơ người dùng hiện tại |
| `PATCH` | `/api/v1/me` | `200` | Cập nhật `fullName` (bắt buộc), `phone` (tùy chọn) |
| `GET` | `/api/v1/me/addresses` | `200` | Danh sách địa chỉ (mặc định lên đầu) |
| `POST` | `/api/v1/me/addresses` | `201` | Thêm địa chỉ (`recipientName`, `phone`, `province`, `district?`, `ward`, `streetLine`, `isDefault?`) |
| `PATCH` | `/api/v1/me/addresses/{addressId}` | `200` | Cập nhật địa chỉ |
| `DELETE` | `/api/v1/me/addresses/{addressId}` | `204` | Xóa địa chỉ |

### C. Giỏ hàng (Yêu cầu `Bearer JWT`)
| Method | Endpoint | Status | Ghi chú cho FE |
|---|---|---|---|
| `GET` | `/api/v1/cart` | `200` | Giá & `subtotal` luôn được server tính lại mới nhất; mỗi item có `availableStock` |
| `POST` | `/api/v1/cart/items` | `200` | `{ variantId, quantity }` (`1..20`); nếu đã có trong giỏ thì cộng dồn (tối đa 20) |
| `PATCH` | `/api/v1/cart/items/{itemId}` | `200` | `{ quantity }` (`1..20`); trả về `Cart` đã cập nhật |
| `DELETE` | `/api/v1/cart/items/{itemId}` | `200` | **Trả `200` kèm `Cart` mới** (không phải `204`) |
| `DELETE` | `/api/v1/cart` | `204` | Làm trống toàn bộ giỏ hàng |

### D. Staff Auth nội bộ (`STAFF` / `ADMIN`)
| Method | Endpoint | Auth | Status | Ghi chú cho FE |
|---|---|---|---|---|
| `POST` | `/api/v1/staff/auth/login` | Public | `200` | Đăng nhập `STAFF`/`ADMIN` bằng `{ email, password }` → JWT nội bộ HS256; `401 INVALID_CREDENTIALS`, `403 STAFF_ONLY`, `423 ACCOUNT_LOCKED`, `429 RATE_LIMITED` + `Retry-After` |
| `POST` | `/api/v1/staff/auth/change-password` | JWT nội bộ (`STAFF`/`ADMIN`) | `204` | `{ currentPassword, newPassword }`; `400 INVALID_CURRENT_PASSWORD` / `PASSWORD_UNCHANGED` / `VALIDATION_ERROR`, `401`, `403`, `423 ACCOUNT_LOCKED` |

### E. Đặt hàng, Thanh toán & Thông báo
| Method | Endpoint | Auth | Status | Ghi chú cho FE |
|---|---|---|---|---|
| `POST` | `/api/v1/orders` | JWT | `201` | Header `Idempotency-Key: <uuid>`; body chọn `addressId` **hoặc** điền tay (`recipientName`, `recipientPhone`, `shippingAddress`) + `paymentMethod` (`COD`\|`SEPAY`) + `note?`. Tự xóa giỏ hàng sau khi đặt |
| `GET` | `/api/v1/orders` | JWT | `200` | Query: `status?`, `page`, `size` |
| `GET` | `/api/v1/orders/{orderCode}` | JWT | `200` | Chi tiết đơn gồm `items`, `shipments`, `statusHistory` |
| `POST` | `/api/v1/orders/{orderCode}/cancel` | JWT | `200` | Body `{ reason? }`; chỉ hiện nút hủy khi `PENDING` hoặc `CONFIRMED` |
| `POST` | `/api/v1/orders/{orderCode}/payment/retry` | JWT | `200` | Tạo lại `PaymentSession` SePay khi `PENDING` + `UNPAID` + chưa quá `paymentExpiresAt` |
| `POST` | `/api/v1/orders/guest` | Public | `201` | Header `Idempotency-Key: <uuid>`; Guest Checkout truyền `guestEmail`, `guestPhone`, địa chỉ, `paymentMethod`, `items: [{ variantId, quantity }]` |
| `POST` | `/api/v1/orders/guest/lookup` | Public | `200` | `{ orderCode, contact }` (`contact` phải khớp `guestEmail` hoặc `guestPhone`) |
| `GET` | `/api/v1/payments/{orderCode}/status` | JWT | `200` | Dùng để polling kết quả thanh toán SePay (`UNPAID` → `PAID`) |
| `POST` | `/api/v1/payments/sepay/webhook` | SePay IPN | `200` | Chỉ dành cho cổng SePay gọi về BE (FE không gọi endpoint này) |
| `GET` | `/api/v1/notifications` | JWT | `200` | Query: `page`, `size` |
| `PATCH` | `/api/v1/notifications/{notificationId}/read` | JWT | `204` | Đánh dấu 1 thông báo đã đọc |
| `PATCH` | `/api/v1/notifications/read-all` | JWT | `204` | Đánh dấu tất cả thông báo đã đọc |

### F. Quản trị Admin (`STAFF` / `ADMIN`)
- Tất cả `/api/v1/admin/**` yêu cầu `STAFF` hoặc `ADMIN`, riêng **`/api/v1/admin/users/**` bắt buộc `ADMIN`**.

| Method | Endpoint | Role | Status | Ghi chú |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/categories` | STAFF/ADMIN | `200` | Toàn bộ danh mục (gồm `HIDDEN`) |
| `POST` | `/api/v1/admin/categories` | STAFF/ADMIN | `201` | Tạo danh mục |
| `PATCH` | `/api/v1/admin/categories/{categoryId}` | STAFF/ADMIN | `200` | Cập nhật danh mục |
| `GET` | `/api/v1/admin/products` | STAFF/ADMIN | `200` | Query `page`, `size` (gồm `HIDDEN`, trừ đã xóa mềm) |
| `POST` | `/api/v1/admin/products` | STAFF/ADMIN | `201` | Tạo sản phẩm |
| `PATCH` | `/api/v1/admin/products/{productId}` | STAFF/ADMIN | `200` | Cập nhật / ẩn sản phẩm |
| `DELETE` | `/api/v1/admin/products/{productId}` | STAFF/ADMIN | `204` | Xóa mềm (`deleted_at`, `status=HIDDEN`, giải phóng slug) |
| `POST` | `/api/v1/admin/products/{productId}/variants` | STAFF/ADMIN | `201` | Thêm biến thể (tự cập nhật `base_price` = MIN variant active) |
| `PATCH` | `/api/v1/admin/variants/{variantId}` | STAFF/ADMIN | `200` | Sửa giá/tồn/trạng thái biến thể |
| `POST` | `/api/v1/admin/products/{productId}/images` | STAFF/ADMIN | `201` | Gắn URL ảnh (`isPrimary: true` tự reset ảnh chính cũ) |
| `GET` | `/api/v1/admin/orders` | STAFF/ADMIN | `200` | Query `status?`, `paymentStatus?`, `page`, `size` (dùng lọc hàng đợi hoàn tiền) |
| `PATCH` | `/api/v1/admin/orders/{orderCode}/status` | STAFF/ADMIN | `200` | `{ targetStatus, reason?, restock? }` đi qua `OrderStateMachine` |
| `POST` | `/api/v1/admin/orders/{orderCode}/shipments` | STAFF/ADMIN | `201` | Tạo vận đơn (`CONFIRMED` hoặc `SHIPPING`) |
| `PATCH` | `/api/v1/admin/shipments/{shipmentId}` | STAFF/ADMIN | `200` | Cập nhật trạng thái vận đơn + `codCollectedAt` (tự chuyển COD → `PAID`) / `codRemittedAt` |
| `POST` | `/api/v1/admin/orders/{orderCode}/refund` | STAFF/ADMIN | `201` | `{ amount, reason, providerTransactionId? }` (ghi nhận hoàn tiền thủ công, chặn vượt `PAID`) |
| `GET` | `/api/v1/admin/users` | **ADMIN** | `200` | Query `role?`, `status?`, `page`, `size` |
| `POST` | `/api/v1/admin/users` | **ADMIN** | `201` | Tạo tài khoản nhân sự `STAFF`/`ADMIN`: `{ email, fullName, password, role }` → `UserProfile`; trùng email → `409` |
| `PATCH` | `/api/v1/admin/users/{userId}` | **ADMIN** | `200` | `{ role?, status? }` (BE chặn tự khóa hoặc tự hạ quyền chính mình) |
| `GET` | `/api/v1/admin/stats/overview` | STAFF/ADMIN | `200` | Query `from?`, `to?` (ISO-8601 UTC) → `totalRevenue`, `totalOrders`, `pendingOrders`, `completedOrders`, `topProducts` |

---

## 5. Lưu ý triển khai các luồng nghiệp vụ quan trọng ở FE

1. **Chống bấm đúp khi Đặt hàng (`Idempotency-Key`):**
   - Sinh 1 UUIDv4 cho mỗi phiên nhấn nút "Đặt hàng" và gửi qua header `Idempotency-Key`. Nếu mạng lag/retry cùng key, BE trả lại đúng đơn đã tạo (`201`) mà không tạo trùng đơn hoặc trừ kho 2 lần.
2. **Luồng thanh toán SePay Sandbox:**
   - Khi đặt hàng chọn `paymentMethod: "SEPAY"`, response trả về `PlaceOrderResponse`:
     - `order.paymentExpiresAt`: dùng để hiển thị đồng hồ đếm ngược (mặc định 30 phút).
     - `payment.requiresRedirect === true`: FE tạo form ẩn `POST` tới `payment.checkoutUrl` với toàn bộ cặp key-value trong `payment.formFields` (bao gồm `signature`) rồi submit.
   - Khi quay lại trang kết quả: polling `GET /api/v1/payments/{orderCode}/status` (cho user đã đăng nhập) hoặc `POST /api/v1/orders/guest/lookup` (cho Guest) tới khi `paymentStatus === "PAID"`.
   - Nếu khách hủy giữa chừng và chưa hết hạn `paymentExpiresAt`, hiện nút **"Thanh toán lại"** gọi `POST /api/v1/orders/{orderCode}/payment/retry`.
3. **Hiển thị nút chuyển trạng thái đơn ở Admin (`OrderStateMachine`):**
   - `PENDING` → `CONFIRMED` | `CANCELLED` | `REJECTED`
   - `CONFIRMED` → `SHIPPING` | `CANCELLED` | `REJECTED`
   - `SHIPPING` → `COMPLETED` | `DELIVERY_FAILED` *(chỉ bật nút `DELIVERY_FAILED` khi trong `order.shipments` đã có vận đơn ở trạng thái `RETURNED`; cho chọn checkbox `restock` mặc định `true`)*
   - `COMPLETED`, `CANCELLED`, `REJECTED`, `DELIVERY_FAILED` là trạng thái kết thúc (không có nút chuyển tiếp).
4. **Hàng đợi hoàn tiền ở Admin:**
   - Lọc qua `GET /api/v1/admin/orders?status=CANCELLED&paymentStatus=PAID` (và tương tự cho `REJECTED`, `DELIVERY_FAILED`, `PARTIALLY_REFUNDED`).

---

## 6. Dữ liệu mẫu có sẵn ở môi trường `dev` (`V2__seed_dev_catalog.sql`)

Khi chạy BE với profile `dev`, DB đã có sẵn dữ liệu thật để FE lên giao diện ngay:
- **4 danh mục:** `outerwear`, `knitwear`, `dresses`, `skirts`.
- **4 sản phẩm thuộc 2 bộ sưu tập:**
  - `napoleon-gobelin-duo` (`1023`, `DUO_EDIT`, `3.490.000₫` — 2 biến thể Ivory/Mocha)
  - `ribbon-tweed-mini-dress` (`1023`, `ASA_EDIT`, `2.890.000₫` — 2 biến thể Blush S/M)
  - `holiday-cable-knit-cardigan` (`1201`, `RUKA_EDIT`, `2.350.000₫` — 2 biến thể Lavender/Ivory)
  - `satin-bias-pleated-skirt` (`1201`, `DUO_EDIT`, `2.150.000₫` — 2 biến thể Sky S `stock=11`, **Sky M `stock=0` dùng để test UI "Hết hàng"**)
- **Tạo tài khoản `ADMIN` / `STAFF` để test trang quản trị:**
  1. **Cách khuyến nghị (Cụm 1):** `ADMIN` đăng nhập cổng quản trị (`POST /api/v1/staff/auth/login`) rồi gọi `POST /api/v1/admin/users` với `{ email, fullName, password, role }` để tạo tài khoản nhân sự mới.
  2. **Tài khoản seed sẵn từ `V3__staff_local_auth.sql` (dev):** `admin@snidel.vn` (`ADMIN`) và `staff@snidel.vn` (`STAFF`) — đăng nhập qua `POST /api/v1/staff/auth/login`. **Đổi mật khẩu mặc định trước khi dùng ngoài dev** qua `POST /api/v1/staff/auth/change-password`.
  3. **Cách cũ qua Firebase (vẫn dùng cho `CUSTOMER`):** đăng ký trên FE → `POST /api/v1/auth/sync` → nâng `role` trong MySQL → gọi lại `/auth/sync` hoặc `/me`.
