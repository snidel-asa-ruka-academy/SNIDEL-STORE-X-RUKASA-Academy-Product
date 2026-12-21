# FE-RULES.md — Luật code Frontend + App (SNIDEL × ASA & RUKA Store)

> Phạm vi: **Expo (React Native) universal: web + iOS/Android**, và landing page. Backend/Database xem `BE-DB-RULES.md`. FE chỉ phụ thuộc BE qua **hợp đồng API** (`openapi.yaml`), không phụ thuộc cách BE cài đặt.

---

## 0. Khởi động phiên (BẮT BUỘC, không được bỏ qua)

1. **Đọc file này** và `docs/progress-ledger.md` (nếu có).
2. **Nạp skill mặc định (Always-On Core)** từ `C:\Users\amind\.agents\skills\`: `brainstorming`, `writing-plans`, `incremental-implementation`, `systematic-debugging`, `verification-before-completion`, `subagent-driven-development`, `test-driven-development`, `security-and-hardening`, `api-and-interface-design`, `git-workflow-and-versioning`, `using-git-worktrees`, `ponytail-review` / `ponytail-audit`, `graphify` (nếu có `graphify-out/`).
3. **Nạp pack theo việc** từ `C:\Users\amind\.agents\skill-packs\`:
   - **`mobile-react-native`** (luôn nạp cho app): Expo (Router, Native UI, Data Fetching, EAS Build/Update), Callstack React Native Best Practices/Navigation/Testing, Emil Kowalski mobile motion (chỉ khi thật sự cần chuyển động).
   - **`frontend-ui`**: UI engineering, styling, accessibility, fix layout shift, e2e-testing, DevTools.
   - **`design-brand`**: khi làm giao diện/branding (bám landing).
   - `architecture-infra`: khi làm CI/CD, hiệu năng, ADR.
4. **Báo cho Pharita** đã nạp skill nào (1 dòng) rồi mới làm.
5. **Detect, không đoán:** đọc `package.json`/`app.json` để biết version Expo/RN/TypeScript thật; dùng **Context7** tra tài liệu đúng phiên bản (Expo, Tailwind/NativeWind…) thay vì đoán API cũ. Không tự thêm thư viện mới khi chưa hỏi.

> Quên nạp skill = vi phạm luật.

---

## 1. Bối cảnh & ràng buộc (phần FE)

| Mục | Nội dung |
|---|---|
| Sản phẩm | Web + App bán quần áo **SNIDEL × ASA & RUKA** |
| Landing | Web riêng (`snidel-asa-ruka.vercel.app`, repo `s0nwchef/SNIDEL-X-ASA-RUKA-Academy-Product`). Nút **Store** trỏ sang domain store. Không trộn code landing vào repo store |
| Store/App | `store-app/`: Expo Router, TypeScript strict, một codebase cho web + native |
| Yêu cầu giảng viên | **Deploy thật FE** (web trên Vercel), app demo được (EAS build/Expo Go), có **số liệu đo được** |
| Môn liên quan | Di động nâng cao (app), Công nghệ mới (deploy/CI/hiệu năng), Quản lý dự án |
| Ngôn ngữ | Code/identifier/commit: tiếng Anh. **Chữ hiển thị trên UI: tiếng Việt** |

## 2. Cấu trúc repo FE

```
store-app/
├─ app/                 # Expo Router (routes)
├─ src/
│  ├─ features/{catalog,cart,checkout,orders,auth,profile}/{components,hooks,api,types}
│  ├─ components/ui/    # thành phần dùng chung
│  ├─ lib/{apiClient.ts, secureStorage.ts, format.ts}
│  └─ theme/            # màu/typography lấy từ landing
├─ assets/, app.json, eas.json, .env.example
```

---

## 3. Luật code FE / App

- **Expo Router** (file-based), TypeScript **strict**. Một codebase chạy web + iOS + Android; code riêng nền tảng dùng `Platform.select` / file `.web.tsx`.
- Cấu trúc theo feature: `features/{catalog,cart,checkout,orders,auth}/{components,hooks,api,types}`; `components/ui` cho thành phần dùng chung.
- Gọi API: một `apiClient` duy nhất (base URL từ `EXPO_PUBLIC_API_BASE_URL`), gắn token, xử lý 401 (refresh/đăng xuất), map lỗi `ProblemDetail` → thông báo tiếng Việt, hiển thị lỗi theo `field`.
- Dữ liệu server: TanStack Query (cache, retry, phân trang). State cục bộ gọn (Zustand/Context) — hỏi trước khi thêm thư viện mới.
- Token lưu ở `expo-secure-store` (native) / cookie httpOnly hoặc bộ nhớ (web); không lưu token ở nơi lộ.
- Giao diện: theo đúng bảng màu/typography của landing; tối giản, tương phản đạt chuẩn, **không gradient neon, không animation thừa** (Unslop). Dùng ảnh/dữ liệu thật từ API; **không fallback dữ liệu giả** làm sai nghiệp vụ. Phân biệt rõ trạng thái **lỗi** và **rỗng**; có loading skeleton.
- Accessibility: label cho input/nút, kích thước chạm tối thiểu 44px, thứ tự focus hợp lý.
- Hiệu năng: danh sách dùng `FlatList`/`FlashList`, ảnh tối ưu (`expo-image`, kích thước phù hợp), tránh re-render thừa (Callstack best practices).
- Web: tối ưu cho Lighthouse; meta/title cơ bản. Hạn chế SEO của SPA được ghi nhận trong ADR; trang cần SEO nằm ở landing.
- Tính năng app cho môn Di động nâng cao (chọn ≥ 3, ghi vào báo cáo): push notification, đăng nhập Google, camera/ảnh, lưu offline (SQLite/MMKV), deep link, thanh toán, quét mã.
- Test: Jest + React Native Testing Library cho logic/hook/component chính; E2E luồng mua hàng (Playwright cho web, Maestro/Detox tùy chọn).
- Cấm `console.log` còn sót khi merge, cấm `any` không giải thích.

---


### Hợp đồng với BE (FE phải tuân)
- Nguồn sự thật là `openapi.yaml` của BE; type API sinh từ đó (hoặc viết tay khớp tuyệt đối), không đoán trường.
- Lỗi trả về theo **`ProblemDetail`** (`status`, `title`, `detail` tiếng Việt, `field`, `code`): hiển thị `detail`, gắn lỗi vào ô nhập theo `field`, xử lý nhánh theo `code`.
- `401` → thử làm mới token hoặc đăng xuất; `403` → thông báo không đủ quyền; `409` (hết hàng, sai trạng thái) → hiển thị lý do và tải lại dữ liệu; `423` → hiện thời gian khóa còn lại.
- **Không tính tiền/giá ở FE làm nguồn sự thật**: FE chỉ hiển thị, tổng tiền cuối cùng lấy từ BE.
- Tiền định dạng `vi-VN` (VND); thời gian BE trả UTC, FE hiển thị `Asia/Ho_Chi_Minh`.
- Danh sách phân trang theo cấu trúc BE (page/size); không tải toàn bộ.

---

## 4. Deploy & số liệu (FE)

| Thành phần | Nơi chạy | Ghi chú |
|---|---|---|
| Landing | Vercel (đã có) | nút Store → domain store |
| Store web (Expo export) | Vercel | `npx expo export -p web`, output `dist`; biến `EXPO_PUBLIC_API_BASE_URL` trỏ BE |
| App | EAS Build (APK) / Expo Go cho demo | |

**Số liệu phải đo, lưu ở `docs/metrics/` (ghi ngày đo, thiết bị/cấu hình, tool):**
- Lighthouse (Performance, LCP, CLS, TBT) mobile + desktop cho trang chủ, danh sách, chi tiết, giỏ hàng; Vercel Analytics.
- Kích thước bundle web; thời gian khởi động app, FPS danh sách dài trên thiết bị thật.
- Tỷ lệ lỗi gọi API quan sát từ FE, thời gian tải màn hình chính.
- Chất lượng: số test, coverage, thời gian build CI.

**CI/CD (GitHub Actions):** `push/PR` → type-check + lint + test → build web → deploy Vercel (main). Biến môi trường để ở Vercel/EAS secrets, chỉ commit `.env.example`. Chỉ biến `EXPO_PUBLIC_*` được lộ ra client, **không bao giờ đưa secret vào đó**.

> **Tên biến môi trường chuẩn:** dùng `EXPO_PUBLIC_API_BASE_URL` cho base URL của Backend. `apiClient` vẫn đọc `EXPO_PUBLIC_API_URL` như fallback tương thích ngược cho các bản build cũ — không dùng cho cấu hình mới.

---

## 5. Quy trình làm việc

- **Slice dọc nhỏ**: mỗi slice = 1 màn hình/luồng chạy được với API thật (hoặc mock bám đúng `openapi.yaml` khi BE chưa xong, ghi rõ là mock). Ghi `docs/progress-ledger.md`.
- Thứ tự gợi ý: khung + theme + apiClient → Auth → Catalog (danh sách, chi tiết) → Cart → Checkout/Orders → Profile → Admin (nếu làm trên web) → Deploy & đo → Tối ưu.
- Task phức tạp: `brainstorming` → `writing-plans`. Bug khó: `systematic-debugging`.
- Git: nhánh `feat/…`, `fix/…`; Conventional Commits (`feat(cart): ...`); PR nhỏ; không commit `.env`.
- Quality gate cuối feature: type-check + test xanh → `ponytail-review`.
- **Cấm** tự `push`/merge/deploy khi chưa được Pharita đồng ý.

---

## 6. Definition of Done (FE/App)

- [ ] `tsc --noEmit`, lint, test xanh; không `any` vô cớ, không `console.log` sót.
- [ ] Chạy thật trên web **và** ít nhất một nền tảng native (hoặc Expo Go); có ảnh/ghi chú kết quả.
- [ ] Có đủ trạng thái: loading, lỗi, rỗng, thành công; thông báo tiếng Việt.
- [ ] Xử lý đúng `ProblemDetail`; không tin/tự tính giá ở FE.
- [ ] Accessibility cơ bản (label, tap target ≥ 44px, tương phản).
- [ ] Không secret trong code; `.env.example` cập nhật khi thêm biến.
- [ ] Hiệu năng: không re-render thừa rõ ràng, danh sách dùng `FlatList`/`FlashList`, ảnh tối ưu.
- [ ] Cập nhật `progress-ledger.md`; nếu liên quan deploy thì có số liệu trong `docs/metrics/`.

---

## 7. Quyết định đã chốt

1. **Kiến trúc FE:** Expo universal (1 codebase cho web + iOS/Android) tại `store-app/`.
2. **Thư viện chuẩn đã duyệt:** TanStack Query, Zustand, NativeWind/Tailwind, FlashList (`@shopify/flash-list`), `expo-image`, `expo-secure-store`.
3. **Tính năng native (môn Di động nâng cao):** push notification, Google login, thanh toán, quét mã, và AI Virtual Try-On (tải ảnh lên ghép trang phục xem trước — **phát triển sau cùng khi bộ core đã hoàn thành**).
4. **Trang Admin:** tách riêng repo/app để làm hoàn chỉnh.
