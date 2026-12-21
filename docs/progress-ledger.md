# Progress Ledger — SNIDEL × ASA & RUKA Store (BE & DB)

> Cập nhật theo từng slice dọc để không mất dấu ngữ cảnh qua các phiên làm việc.

---

## 1. Quyết định kiến trúc đã chốt (từ Pharita)

| Hạng mục | Quyết định | Tài liệu |
|---|---|---|
| Kiến trúc BE | Modular Monolith (`com.snidel.store`), package-by-feature (8 module, đồ thị DAG không chu trình) | [ADR-0001](./adr/0001-modular-monolith-architecture.md) |
| Xác thực | **Cách B:** Firebase Auth (Email + Google) + Spring Security Resource Server + MySQL `users` (gộp đơn guest ở mọi `/auth/sync` khi `email_verified == true`) | [ADR-0002](./adr/0002-firebase-auth-with-mysql-users.md) |
| Thanh toán | `COD` + **SePay Payment Gateway Sandbox** (HMAC-SHA256 + IPN `SELECT ... FOR UPDATE` + `DuplicateKeyException` + TTL hết hạn + Retry + Hàng đợi & giới hạn hoàn tiền) | [ADR-0003](./adr/0003-payment-strategy-cod-sepay-sandbox.md) |
| Database & Hosting | MySQL 8+ (InnoDB, `utf8mb4`, UTC `time_zone = '+00:00'`), Flyway, **Free-tier trước**, **Gói A (14 bảng)** | [ADR-0004](./adr/0004-database-mysql-flyway-and-free-hosting.md) |
| Bảng để dành sau MVP | `stock_movements`, `coupons`/`order_coupons`, `cost_price`, `order_sequences`, RMA, `collections`, reviews... | [schema-backlog.md](./architecture/schema-backlog.md) |
| Spring Modulith / ArchUnit | Để ngỏ (Pharita sẽ báo khi cần) | `BE-DB-RULES.md` §10 |
| Microservices / Phân công | Để ngỏ | `BE-DB-RULES.md` §10 |

---

## 2. Lộ trình & Trạng thái các Slice

| Slice | Phạm vi | Trạng thái | Kết quả / Ghi chú |
|---|---|---|---|
| **Slice 0 (v3 — Gói A)** | Contract-First: ERD 14 bảng, Module Architecture (DAG, hết vòng `order <-> payment`), `openapi.yaml` (37 paths), 4 ADR, `schema-backlog.md`, Ledger | **DONE** | Khóa sạch toàn bộ checklist 2 vòng review DB (2026-12-13) |
| **Slice 1** | Scaffold `backend/` chuẩn IntelliJ root (Java 21, Spring Boot 4.1.2, Flyway `V1__init.sql` 14 bảng + table-level `CHECK` + UTC, `SecurityConfig` + `GlobalExceptionHandler` `ProblemDetail`, `infra/docker-compose.yml`, GitHub Actions CI) + tạo DB `snidel_store` trên MySQL `8.4.9` | **DONE** | `./mvnw.cmd verify` PASS (9/9 tests, JaCoCo 17 classes); chạy thật trên MySQL `8.4.9` (`V1` OK, `/actuator/health` 200 UP, `/api/v1/me` 401 `ProblemDetail`) |
| **Slice 2** | Module `identity`: Firebase JWT Resource Server (`snidel-asa-ruka-store-f5174`), `POST /api/v1/auth/sync` (check `email_verified` mỗi lần sync, phát `UserSyncedEvent` gộp đơn guest ở `order`), `/api/v1/me`, `/api/v1/me/addresses` | **DONE** | `./mvnw.cmd verify` PASS (23/23 tests, JaCoCo 34 classes); Hibernate `ddl-auto: validate` + `/actuator/health` 200 + `/auth/sync` 401 OK trên MySQL `8.4.9`. |
| **Slice 3** | Module `catalog`: `categories`, `products` (slug `<=190`, `base_price` = MIN variant active), `product_variants` (`compare_at_price`, atomic stock + `version + 1`), `product_images`, lọc/phân trang batch chống N+1, `CatalogApi`, seed dev `V2__seed_dev_catalog.sql` | **DONE** | `./mvnw.cmd verify` PASS (37/37 tests, JaCoCo 53 classes); Hibernate `ddl-auto: validate` + `V2` seed + các endpoint `/api/v1/categories`, `/api/v1/products`, `/api/v1/products/{slug}` (`200` & `404`) chạy thật OK trên MySQL `8.4.9` |
| **Slice 4** | Module `cart`: `Cart` & `CartItem` (scalar FK `user_id`/`variant_id`), `CartApi` (`getCartItemsForCheckout`, `clearCartByUserId`), tính lại giá từ `CatalogApi` batch chống N+1, kiểm trạng thái/tồn kho/tối đa 20 sp, sở hữu item (`404`), `GET/DELETE /api/v1/cart`, `POST/PATCH/DELETE /api/v1/cart/items` | **DONE** | `./mvnw.cmd verify -B` PASS (52/52 tests, JaCoCo 62 classes); Hibernate `ddl-auto: validate` (8 JPA repositories) + `/actuator/health` 200 + `/api/v1/cart` 401 OK trên MySQL `8.4.9` (boot cổng `8081`) |
| **Slice 5** | Module `order` + `payment` + `notification`: `OrderStateMachine` + `order_status_history`, `shipments` (chỉ `DELIVERY_FAILED` khi `RETURNED`), `Idempotency-Key`, trừ/hoàn tồn kho nguyên tử (`variant_id ASC`, `version + 1`), `COD` (`PAID` khi thu hộ/hoàn tất + auto-cancel 48h) + `SePay Sandbox` + `retry` + TTL job (`SELECT ... FOR UPDATE`) + IPN Webhook (`PaymentWebhookVerifiedEvent` sync + idempotency chống `rollback-only`) + Refund (`SUM <= PAID`), Domain Events (`AFTER_COMMIT` + `@Async`, skip in-app cho guest) | **DONE** | `./mvnw.cmd verify -B` PASS (71/71 tests, JaCoCo 130 classes); Hibernate `ddl-auto: validate` (14/14 JPA repositories) + 13/13 bài test E2E live qua plugin Postman Studio trên MySQL `8.4.9` (gồm Guest Checkout SEPAY, Idempotency Replay, SePay HMAC Webhook -> `PAID`, Duplicate Webhook 200 idempotent, Bench 30 req/5 conc 100% OK) |
| **Slice 6** | Module `admin`: thin controllers gọi `CatalogApi`, `OrderApi`, `IdentityApi` (18 endpoints: CRUD catalog/variants/images, quản lý đơn + chuyển trạng thái + vận đơn + đối soát COD + hoàn tiền thủ công, quản lý user `[ADMIN]` chống tự khóa/hạ quyền, thống kê doanh thu & top sản phẩm) | **DONE** | Hoàn thiện & kiểm chứng RBAC (`401` không token, `403` `CUSTOMER`, `403` `STAFF` trên `/admin/users`, `200`/`204` `STAFF`/`ADMIN`) trong `AdminControllersTest` và live check trên MySQL `8.4.9` |
| **Staff Auth (`V3` + commit `47e186e`, `0016329`)** | Xác thực nội bộ `STAFF`/`ADMIN`: migration `V3__staff_local_auth.sql` thêm `users.password_hash` (BCrypt) + seed `admin@snidel.vn` / `staff@snidel.vn`; `POST /api/v1/staff/auth/login` cấp JWT HS256 nội bộ; `POST /api/v1/admin/users` `[ADMIN]` tạo tài khoản nhân sự (`email`, `fullName`, `password`, `role`); tách repo Admin Portal `snidel-admin-web` (`https://github.com/snidel-asa-ruka-academy/snidel-admin-web`) | **DONE** | `openapi.yaml` cập nhật path + schema `StaffLoginRequest`/`StaffLoginResponse`/`AdminCreateUserRequest`; `AdminControllersTest` & `IdentityServiceTest` PASS |
| **Hardening (Audit A1a–A5b)** | `GlobalExceptionHandler` (`ErrorResponseException` 404/405/415 + `DataIntegrityViolationException` 409), `AsyncConfig` (`CallerRunsPolicy` + `AsyncUncaughtExceptionHandler` + SMTP timeout), `SePayProperties` fail-fast `@NotBlank`, `Idempotency-Key` `TransactionTemplate`, Testcontainers MySQL 8.4.9 (atomic stock, idempotency, webhook race), tách `OrderService` thành 4 service + `OrderApiFacade` + `PaymentWebhookVerifiedListener`, `PaymentMethod`/`PaymentStatus` → `payment.api`, `Clock`/`Texts`/`JsonMapper`, JSON `logback-spring.xml` + MDC `orderCode`, graceful shutdown, `jacoco:check` (65%/35%) + SpotBugs (`threshold=High`) | **DONE** | `./mvnw.cmd verify -B` PASS (**19 suites / 88 tests**, gồm 4 Testcontainers MySQL 8.4.9), JaCoCo **66.07% line / 36.61% branch**, SpotBugs **0 bugs** (2026-12-16) |
| **Hardening Cụm 1** | BE: siết `STAFF_JWT_SECRET` fail-fast (`@Validated`, `@Size(min=32)`, bỏ default ở `application.yml`, ép env ở prod), chặn `LOCKED` toàn cục `423 ACCOUNT_LOCKED`, rate limit login 10 fail/15 phút → `429 RATE_LIMITED` + `Retry-After`, `POST /api/v1/staff/auth/change-password` (`204`, `400 INVALID_CURRENT_PASSWORD`/`PASSWORD_UNCHANGED`), đồng bộ `Clock`; FE: fix double token refresh `401` (`apiClient`), copy mã đơn thật bằng `expo-clipboard`, CI `frontend-ci.yml`; Docs: đồng bộ `openapi.yaml` (39 paths), ERD, Postman, Handoff, `FE-RULES.md` (`EXPO_PUBLIC_API_BASE_URL`) | **DONE** | Đã merge `ecd557f` vào `main`; `Backend CI` & `Frontend CI` trên GitHub Actions đều **PASS** (2026-12-21) |
| **Voice Stylist Pha 1 (HTTP Streaming)** | BE module `voice/` + FE `store-app/app/voice-stylist.tsx` + OpenAPI (**42 paths**) | **IN PROGRESS** | Contract, cấu hình `.env.example` và tích hợp tính năng đang được triển khai |
| **Slice 7** | Deploy Free-tier (BE + MySQL) + đo số liệu (`k6`, cold start, JaCoCo, UptimeRobot) vào `docs/metrics/` | **IN PROGRESS** | Đã chuyển từ Railway Trial sang **$0 vĩnh viễn**: **Render Free Docker** (`https://snidel-store-api.onrender.com`, Singapore, 512 MB RAM) + **TiDB Cloud Starter** (`snidel-store`, AWS Singapore `ap-southeast-1`, TLS) + **UptimeRobot** keepalive; chờ đo `k6` & Uptime ≥ 7 ngày |

---

## 3. Danh sách Artifact Slice 0 (Gói A — v3)

- `openapi.yaml` — Hợp đồng OpenAPI 3.1.0 cho toàn bộ endpoint MVP (`Health`, `Identity`, `Catalog`, `Cart`, `Orders` + guest lookup + `Idempotency-Key` + `payment/retry`, `Payments` + SePay webhook, `Notifications`, `Admin` + `shipments` + `refund`)
- `docs/architecture/erd.md` — Sơ đồ ERD Mermaid + đặc tả **14 bảng** MySQL (kèm table-level `CHECK`, UTC timezone, `merchant_request_id`, chuẩn hóa `"" -> NULL`)
- `docs/architecture/module-architecture.md` — Sơ đồ DAG 8 module (không vòng lặp), `OrderStatus` State Machine (`DELIVERY_FAILED` sau `RETURNED`), bảo mật Firebase `email_verified`, chống deadlock drop, SePay Sandbox + TTL + Retry + Refund, Domain Events, 8 Design Patterns
- `docs/architecture/schema-backlog.md` — Ghi chú giới hạn MVP đã chấp nhận + DDL dự kiến mở rộng sau khi xong sớm
- `docs/pm/business-analysis-and-use-cases.md` — Phân tích 7 quy trình nghiệp vụ + 46 Use Case MVP (`UC001`–`UC046`) + 7 Backlog (`BL01`–`BL07`) + Hạ tầng (`IN01`–`IN18`) + Phi chức năng (`NF01`–`NF10`)
- `docs/pm/snidel-store-checklist.xlsx` — File Excel 6 sheet (`Hướng dẫn`, `Tổng hợp`, `Chức năng`, `Hạ tầng`, `Phi chức năng`, `CSDL`) có công thức tự tổng hợp tiến độ
- `docs/adr/0001-modular-monolith-architecture.md`
- `docs/adr/0002-firebase-auth-with-mysql-users.md`
- `docs/adr/0003-payment-strategy-cod-sepay-sandbox.md`
- `docs/adr/0004-database-mysql-flyway-and-free-hosting.md`

---

## 4. Lộ trình & Trạng thái Frontend / App (`store-app/`, Expo Universal)

### Quyết định FE đã chốt
- **Codebase:** Expo Universal (`store-app/` — 1 codebase cho Web, iOS, Android); **trang Admin đã tách riêng repo `snidel-admin-web`** (`https://github.com/snidel-asa-ruka-academy/snidel-admin-web`, deploy `https://snidel-admin-web.vercel.app/login`), dùng `POST /api/v1/staff/auth/login` với JWT nội bộ HS256.
- **Thư viện chuẩn:** Expo Router, TypeScript strict, TanStack Query, Zustand, NativeWind v4 / Tailwind CSS, `@shopify/flash-list`, `expo-image`, `expo-secure-store`, `lucide-react-native`, Firebase Auth SDK (`firebase`).
- **Tính năng Di động nâng cao (`NF09`):** Push Notification, Google Login, Thanh toán SePay, Quét mã QR/Barcode, và AI Virtual Try-On (làm sau cùng ở Slice 7 sau khi core hoàn thành).

### Trạng thái từng bước FE

| Bước / Slice | Phạm vi | Trạng thái | Kết quả / Ghi chú |
|---|---|---|---|
| **Slice 0 (Khung `store-app/`)** | Expo SDK `58.1.3`, RN `0.88.2`, React `19.3.0`, TS `6.0.3` strict, NativeWind `4.2.7`, theme SNIDEL, `format.ts`, `secureStorage`, `Button`, `StateView`, 4 tab tiếng Việt | **DONE** | `tsc --noEmit` exit 0, Jest PASS, `expo export -p web` ra `dist/` exit 0 |
| **Cụm 1 FE Fix + CI** | Fix double token refresh khi `401` trong `apiClient.ts`, copy mã đơn thật (`expo-clipboard`) trên Web/iOS/Android, thêm `.github/workflows/frontend-ci.yml` (`pnpm typecheck` → `test` → `export:web`), chuẩn hóa `EXPO_PUBLIC_API_BASE_URL` (fallback `EXPO_PUBLIC_API_URL`) | **IN PROGRESS** | Theo PLAN Cụm 1 Task 2 |
| **UI/UX Stitch (20 màn hình)** | Thiết kế trọn bộ 20 màn hình mobile Light Editorial trên Google Stitch (`projects/15208835719869565090`, Design System `assets/64e237dd95a74799bd79fa02fb82e4ce`) | **DONE** | Chi tiết & link ảnh preview lưu tại [ui-ux-stitch-spec.md](./ui-ux-stitch-spec.md) |
| **Bước 0.5 (Đồng bộ Contract)** | Cài `firebase@13.5.0`, tạo `src/lib/firebase.ts`, đồng bộ `src/types/pagination.ts` (`items`/`meta`) & `src/types/api.ts` khớp `openapi.yaml`, nâng cấp `apiClient.ts` (`Idempotency-Key`, auto refresh token retry 1 lần khi `401`, callback `423 ACCOUNT_LOCKED`) | **DONE** | `tsc --noEmit` exit 0 · Jest **2/2 suites (11/11 tests)** PASS · `expo export -p web` ra `dist/` exit 0 |
| **UI Thuần 20 Màn hình (Stitch v2)** | Đổi font `Poppins` (`@expo-google-fonts/poppins`), `FloatingTabBar` Charcoal pill, 10 UI components + code trọn bộ **20 màn hình thuần UI** (khớp Stitch v2 `3835739977826706311` + màu SNIDEL) | **DONE** | `tsc --noEmit` exit 0 · Jest **3/3 suites (15/15 tests)** PASS · `expo export -p web` (27 bundles) exit 0 · Browser QA `390×844` PASS |
| **Slice 1 (Auth, Profile, Địa chỉ)** | `UC008`–`UC012`, `UC024` (Firebase Email/Google + `/auth/sync` + `/me` + `/me/addresses`) | **DONE** | Tạo `src/features/auth/` (`authApi`, `authStore`, `firebaseAuthService`, `AuthProvider`, `useAuthQueries`), nối API thật cho `auth/index.tsx`, `auth/recovery.tsx`, `(tabs)/profile.tsx`, `addresses.tsx` (kèm `423 ACCOUNT_LOCKED` auto-logout & `ProblemDetail` field errors) |
| **Slice 2 (Trang chủ & Catalog)** | `UC001`–`UC004` (Danh mục, tìm kiếm/lọc, chi tiết biến thể màu/size) | **DONE** | Tạo `src/features/catalog/` (`catalogApi`, `filterStore`, `media`, `useCatalogQueries`), nối `/api/v1/categories`, `/api/v1/products`, `/api/v1/products/{slug}` cho `(tabs)/index.tsx`, `search.tsx`, `filter.tsx`, `product/[slug].tsx` |
| **Slice 3 (Giỏ hàng)** | `UC005`, `UC013`–`UC015` (Guest local cart + sync + `/api/v1/cart`) | **DONE** | Tạo `src/features/cart/` (`cartApi`, `guestCartStore`, `useCartQueries`), tự động đồng bộ giỏ Guest khi đăng nhập, nối API thật vào `product/[slug].tsx` & `(tabs)/cart.tsx` |
| **Slice 4 (Checkout, SePay, Đơn hàng)** | `UC006`–`UC007`, `UC016`–`UC021` (`Idempotency-Key`, SePay sandbox + polling + retry, chi tiết & hủy đơn) | **DONE** | Tạo `src/lib/idempotency.ts` & `src/features/orders/`, nối API thật vào `checkout.tsx`, `guest-checkout.tsx`, `sepay-payment.tsx`, `order-success.tsx`, `(tabs)/orders.tsx`, `order/[code].tsx`, `guest-lookup.tsx` |
| **Slice 5 (Thông báo in-app)** | `UC022`–`UC023` | **DONE** | Tạo `src/features/notifications/` và nối API thật vào `notifications.tsx` (nhóm theo ngày VN, đánh dấu đọc & đọc tất cả) |
| **Slice 6 (Tính năng Di động nâng cao)** | `NF09`: Push Notification, Google Login mobile, Quét mã QR, SePay WebView/Deep Link | PENDING | — |
| **Slice 7 (AI Virtual Try-On)** | Tải ảnh người dùng lên ghép trang phục xem trước | PENDING | Phát triển sau cùng khi bộ core hoàn thành |
| **Release & Metrics** | Deploy Vercel + EAS Build APK + Playwright E2E + đo Lighthouse/FPS vào `docs/metrics/` | PENDING | — |
