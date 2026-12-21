# Tổng hợp công việc — 21/12/2026

Báo cáo tóm tắt toàn bộ các cụm công việc, bản vá kỹ thuật và kết quả kiểm chứng trong phiên làm việc ngày **21/12/2026** trên hệ sinh thái **SNIDEL × ASA & RUKA Store** (Backend Spring Boot 4.1.2 + Storefront Expo SDK 58 + Hạ tầng Production).

- **Quy trình thực thi:** `bmad-gsd-orca` qua Orca Orchestration (chốt spec, chia batch worker độc lập, trực tiếp review diff & verify trước khi merge).
- **Tổng số commit tính năng/vá lỗi/hạ tầng trên `main`:** 16 commit (`c573b79` → `7c8c0ab`), chưa tính 2 commit tài liệu này.

---

## 1. Bảo mật Staff Auth, vá lỗi Frontend & thiết lập CI

- **Commits:** `0c283af`, `c573b79`, `b59a5d3`
- **Backend (`0c283af`):**
  - Ràng buộc fail-fast cho `StaffJwtProperties` (`@Validated`, `@NotBlank`, `@Size(min=32)`), gỡ secret fallback khỏi `application.yml` (giữ default riêng cho `dev`, ép bắt buộc biến môi trường ở `prod`).
  - Thêm `LockedAccountFilter` chạy sau bearer auth, trả `423 ACCOUNT_LOCKED` (`application/problem+json`) trên toàn bộ endpoint cần xác thực khi tài khoản bị khóa.
  - Thêm `StaffLoginRateLimiter` trong bộ nhớ (`10` lần sai / `15` phút theo `ip + email` → `429 RATE_LIMITED` kèm header `Retry-After`).
  - Thêm endpoint `POST /api/v1/staff/auth/change-password` cho `STAFF`/`ADMIN` (trả `204`, kiểm tra mật khẩu hiện tại và chặn đặt lại mật khẩu trùng cũ).
  - Đồng bộ `Instant.now()` còn sót sang `Instant.now(clock)`.
- **Storefront (`c573b79`):**
  - Khử lặp refresh token khi nhiều request cùng dính `401` trong `store-app/src/lib/apiClient.ts`.
  - Bổ sung `expo-clipboard` cho sao chép thông tin chuyển khoản trên `store-app/app/sepay-payment.tsx` (hỗ trợ Web/iOS/Android).
  - Tạo `.github/workflows/frontend-ci.yml` (Node 22, pnpm: frozen install, `typecheck`, `test`, `export:web`).
- **Contract & Tài liệu (`b59a5d3`):**
  - Đồng bộ `openapi.yaml`, `docs/architecture/erd.md`, `docs/progress-ledger.md`, `docs/frontend-handoff.md`, Postman collection và `FE-RULES.md`.

---

## 2. Chuyển hạ tầng Production `$0` vĩnh viễn

- **Commits:** `ed6c1d5`, `e139478`, `aaca8ca`
- **Database:** Chuyển sang **TiDB Cloud Starter** (`snidel-store`, AWS Singapore `ap-southeast-1`, tương thích MySQL 8, TLS `VERIFY_IDENTITY`), chạy sạch Flyway `V1`–`V3` và Hibernate `validate`.
- **Backend API:** Deploy **Render Free Docker** (`https://snidel-store-api.onrender.com`, Singapore, 512 MB RAM) với tinh chỉnh JVM (`-XX:MaxRAMPercentage=52.0 -XX:MaxMetaspaceSize=128m -Xss256k`), Hikari pool (`max=5`, `min=1`, `keepalive=120s`) và `server.forward-headers-strategy=framework`.
- **Keepalive & Admin:**
  - Thiết lập **UptimeRobot Free** ping `GET /actuator/health` mỗi 5 phút để giữ dịch vụ luôn sống.
  - Cập nhật `NEXT_PUBLIC_API_BASE_URL` sang Render và redeploy **Vercel Admin Portal** (`snidel-admin-web`), bổ sung mô tả repo GitHub cho `snidel-admin-web`.
  - Cập nhật `README.md` (`aaca8ca`) và ghi tài liệu tự kiểm tra nội bộ bên ngoài Git (không lưu secret trong repository).

---

## 3. AI Voice Stylist — Giai đoạn 1 (HTTP Streaming Web & Live Production)

- **Commits:** `4929758`, `d017766`, `46b12d6`, `68b5a50`, `38cf9bb`
- **Backend (`com.snidel.store.voice` — `4929758`, `68b5a50`):**
  - Pipeline 3 tầng hoàn chỉnh:
    - **STT:** **Deepgram `Nova-3`** (keyterm thời trang SNIDEL) kèm dự phòng **Cloudflare Workers AI Whisper**.
    - **LLM:** **Google Gemini (`gemini-3.5-flash-lite`)** grounding trực tiếp bằng danh sách sản phẩm thật từ `CatalogApi`.
    - **TTS:** **ElevenLabs (`eleven_flash_v2_5`)** stream `audio/mpeg`, lọc văn bản qua `TtsTextSanitizer`, giới hạn tần suất qua `VoiceRateLimiter` (`15 req/min/IP`).
  - Endpoints công khai: `GET /api/v1/voice/status`, `POST /api/v1/voice/stylist`, `POST /api/v1/voice/chat-tts`; mở CORS `exposedHeaders` cho `X-User-Text`, `X-Reply-Text`, `X-Voice-STT-Provider`.
  - Sửa 2 lỗi boot Spring Boot 4.1.2 trên Render (`RestClient.Builder` bean ở `VoiceHttpConfig` và `@ConstructorBinding` trên nested records của `VoiceProperties`).
- **Storefront Web (`d017766`, `38cf9bb`):**
  - Thêm màn hình `/voice-stylist` (`MediaRecorder`, phát hiện im lặng RMS VAD, barge-in ngắt lời, fallback Web Speech API) và nút **Mic** trên Home.
  - Vá lỗi giả khi dừng/dọn Web audio (`MEDIA_ELEMENT_ERROR: Empty src attribute`) bằng cách gỡ `onended`/`onerror` và `recorder.onstop` trước khi teardown.
- **Tài liệu & biến môi trường (`46b12d6`):** Cập nhật `openapi.yaml`, `backend/.env.example` (không chứa key thật) và `docs/progress-ledger.md`. Các API key free-tier được cấu hình riêng trong `.env` (gitignored) và Render Environment.

---

## 4. Native Mobile (Expo Go) + Thẻ sản phẩm mini, Tự mở sản phẩm & Thêm giỏ trực tiếp

- **Commits:** `5244d5a`, `7d132b8`, `edd0caa`, `46d641e`, `7c8c0ab`
- **Hỗ trợ Native iOS/Android trong Expo Go SDK 58 (`5244d5a`, `7d132b8`):**
  - Cài `expo-audio ~58.0.12` và `expo-file-system ~58.0.18` (đóng gói sẵn trong Expo Go SDK 58, chạy trực tiếp trên điện thoại thật không cần build APK riêng).
  - Sau khi test trên điện thoại Android thật, khắc phục lỗi `Unsupported FormDataPart implementation` bằng cách upload qua chuẩn `{ name, type, bytes() }` của `expo-file-system` `File` (khớp `expo/fetch` SDK 58), bỏ `new Blob([])` trên native.
  - Trải phẳng `RecordingPresets.HIGH_QUALITY.android` (`mpeg4`/`aac`) cho `AudioRecorder`, chặn bản ghi rỗng/quá ngắn, tự dọn file ghi âm tạm, bắt thêm `playbackStatus.error` bất đồng bộ.
  - Nâng cấp UX màn hình `/voice-stylist`: bổ sung `edges={["top", "bottom"]}` cho safe-area, tách rõ nút **Gửi ghi âm** / **Hủy** lúc đang thu âm và **Dừng** lúc đang suy nghĩ/đọc, thêm dòng hướng dẫn theo từng trạng thái.
- **Thẻ sản phẩm mini & Hành động có cấu trúc (`edd0caa`, `46d641e`, `7c8c0ab`):**
  - **Backend (`edd0caa`, `7c8c0ab`):**
    - Mở `CatalogApi.findPublicProductBySlug(String slug)` trả `Optional<ProductDetailResponse>` (chỉ sản phẩm & danh mục `ACTIVE`, không ném lỗi khi thiếu).
    - `VoiceCatalogContextService` build `CatalogSnapshot` một lần mỗi lượt với đủ `[slug: ...]` và các biến thể còn hàng (`colorName/size`, `id`, `tồn kho`).
    - `GeminiLlmClient` chuyển sang JSON structured output (`responseMimeType: application/json`, `responseSchema` gồm 8 trường `actionType`, `actionSlug`, `actionVariantId`, `actionColor`, `actionSize`, `actionQuantity`, `recommendedSlugs`, `reply` — bắt buộc cả 8 trường kèm `propertyOrdering` đặt cụm `action*` trước `reply` và `description` từng trường).
    - `VoiceStylistService` xác thực nghiêm ngặt với DB thật: bỏ qua slug bịa; chỉ phát hành `ADD_TO_CART` khi khớp duy nhất 1 biến thể `ACTIVE` còn hàng (`variantId`, hoặc `color + size`, hoặc duy nhất 1 lựa chọn), ngược lại tự hạ cấp sạch về `OPEN_PRODUCT`; luôn chèn sản phẩm của hành động vào danh sách thẻ (tối đa 3 thẻ).
    - Trả thêm header URL-encoded UTF-8 JSON `X-Voice-Products` và `X-Voice-Action` ở cả `/stylist` lẫn `/chat-tts`, thêm vào CORS `exposedHeaders` (`SecurityConfig`) và cập nhật `openapi.yaml`.
  - **Frontend (`46d641e`):**
    - Parse phòng thủ `X-Voice-Products` và `X-Voice-Action` trong `voiceApi.ts` (không ném lỗi khi header sai định dạng).
    - Tách `cleanupMedia()` khỏi `stopAll()` trong `useVoiceStylist.ts` để tránh race condition khi khách bấm **Hủy**/**Dừng** hoặc đổi lượt.
    - Hiển thị **thẻ sản phẩm mini** ngay dưới câu trả lời Stylist (ảnh, tên, giá VND, edition & tình trạng hàng — chạm để mở `/product/[slug]`).
    - Khi AI chốt `OPEN_PRODUCT`: đọc xong câu xác nhận sẽ **tự mở `/product/[slug]`**, kèm banner **Mở ngay** / **Hủy**.
    - Khi AI chốt `ADD_TO_CART`: thêm thẳng vào giỏ hàng thật (hỗ trợ cả tài khoản đăng nhập lẫn `guestCartStore`), kèm banner **Xem giỏ hàng** / **Xem sản phẩm**.

---

## 5. Bảng tổng hợp các lỗi kỹ thuật đã xử lý

| Vấn đề | Nguyên nhân gốc | Cách khắc phục / Commit |
| --- | --- | --- |
| Render crash khi boot Voice (`UnsatisfiedDependencyException`) | Spring Boot 4.1.2 không tự đăng ký `RestClient.Builder` mặc định | Thêm `@Bean @Scope("prototype") RestClient.Builder` trong `VoiceHttpConfig` (`68b5a50`) |
| `sttConfigured=false` dù đã có env key | Nested Java `record` có nhiều constructor thiếu `@ConstructorBinding` | Bổ sung `@ConstructorBinding` vào compact constructor trong `VoiceProperties` (`68b5a50`) |
| Web báo lỗi giả khi dừng phát âm thanh | `audio.src = ""` kích hoạt `onerror` trước khi hủy handler | Gỡ `onended`/`onerror`/`recorder.onstop`, dùng `removeAttribute("src")` + `load()` (`38cf9bb`) |
| Android báo `Unsupported FormDataPart implementation` | `expo/fetch` SDK 58 bỏ hỗ trợ `{ uri, name, type }` cũ của React Native | Chuyển sang `{ name, type, bytes() }` dùng `File` từ `expo-file-system` (`7d132b8`) |
| `gemini-3.5-flash-lite` trả `ACTION=<none>` khi khách đã đồng ý | `responseSchema` chỉ để `reply` trong `required`, model tự bỏ qua `actionType` | Bắt buộc cả 8 trường + `propertyOrdering` đặt `action*` trước `reply` + `description` (`7c8c0ab`) |
| `/chat-tts` trả `406` thay vì `503 problem+json` | `@PostMapping(produces = "audio/mpeg")` chặn content negotiation lỗi | Gỡ `produces`, giữ header `Content-Type: audio/mpeg` riêng trên response `200` (gộp trong `4929758`) |

---

## 6. Kiểm chứng & Trạng thái hiện tại

- **Backend (JDK 21):**
  - Toàn bộ test suite: **171 tests, 0 failures, 0 errors, 4 skipped** (Testcontainers MySQL khi máy không bật Docker).
  - Subset module `voice`: **43 tests pass (`BUILD SUCCESS`)**.
  - Hợp đồng API: `openapi.yaml` hợp lệ (**42 paths / 52 operations**).
- **Frontend (`store-app/`):**
  - `pnpm typecheck`: **pass (exit 0)**.
  - `pnpm test`: **6 suites / 33 tests pass**.
  - `pnpm export:web`: **pass (exit 0)**.
- **Live Production (`https://snidel-store-api.onrender.com` — commit `7c8c0ab`):**
  - `GET /api/v1/voice/status`: `enabled: true`, `sttConfigured: true` (`deepgram`), `llmConfigured: true` (`gemini`), `ttsConfigured: true` (`elevenlabs`).
  - `POST /api/v1/voice/chat-tts` (`OPEN_PRODUCT`): `200 OK` (`60 KB` MP3), trả đủ `X-Voice-Products` và `X-Voice-Action` (`slug: "ribbon-tweed-mini-dress"`).
  - `POST /api/v1/voice/chat-tts` (`ADD_TO_CART`): `200 OK` (`71 KB` MP3), khớp đúng biến thể thật trên TiDB (`variantId: 3`, `sku: "SN-1023-RTD-BLS-S"`, `Blush/S`, `availableStock: 10`).
  - CORS `Access-Control-Expose-Headers` mở đủ 6 header: `Retry-After, X-User-Text, X-Reply-Text, X-Voice-STT-Provider, X-Voice-Products, X-Voice-Action`.
- **Thiết bị thật:** Đã xác nhận hoạt động trực tiếp trên **Android Expo Go** (`exp://192.168.1.4:8081`).
- **Lưu ý vận hành:** Gói Gemini API Free giới hạn số request/phút nên nếu bấm gửi liên tục sát nhau có thể gặp `503 LLM_UNAVAILABLE` tạm thời trong vài giây.

---

## 7. Danh sách commit trong ngày (`21/12/2026`)

| Giờ | Commit | Mô tả |
| --- | --- | --- |
| 10:19 | `c573b79` | `fix(store-app): deduplicate 401 token refresh, use expo-clipboard, and add frontend CI` |
| 10:19 | `0c283af` | `fix(security): harden staff JWT config, enforce locked 423, rate-limit login, and add change-password` |
| 10:19 | `b59a5d3` | `docs(contract): sync OpenAPI, ERD, Postman, handoff, and rules for staff auth hardening` |
| 10:51 | `ed6c1d5` | `chore(deploy): tune JVM 512MB, Hikari keepalive, and proxy headers for Render + TiDB` |
| 11:21 | `e139478` | `chore(deploy): switch production API base URL to Render + TiDB Cloud` |
| 11:54 | `aaca8ca` | `docs: update README with Render, TiDB Cloud, UptimeRobot, CI, and security hardening` |
| 14:26 | `d017766` | `feat(store-app): add Voice Stylist screen with Web VAD, barge-in, and Web Speech fallback` |
| 14:26 | `4929758` | `feat(voice): add HTTP streaming Voice Stylist module with Deepgram/Cloudflare STT, Gemini LLM, and ElevenLabs TTS` |
| 14:26 | `46b12d6` | `docs(voice): add Voice Stylist endpoints, env vars, and progress ledger entry` |
| 14:57 | `68b5a50` | `fix(voice): provide RestClient.Builder bean and bind nested VoiceProperties records` |
| 15:07 | `38cf9bb` | `fix(voice): clear audio/recorder handlers before teardown to avoid false playback error` |
| 15:20 | `5244d5a` | `feat(voice): enable native iOS/Android mic recording and MP3 playback via expo-audio` |
| 15:42 | `7d132b8` | `fix(voice): use Expo 58 File bytes upload, Android recorder preset, and clear recording controls` |
| 15:57 | `edd0caa` | `feat(voice): return catalog-grounded product cards and OPEN_PRODUCT/ADD_TO_CART actions` |
| 15:57 | `46d641e` | `feat(voice): render mini product cards, post-speech auto-open, and direct add-to-cart` |
| 16:08 | `7c8c0ab` | `fix(voice): require all Gemini action schema fields with propertyOrdering` |
