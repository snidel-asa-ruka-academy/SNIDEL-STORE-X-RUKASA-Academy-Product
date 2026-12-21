# SNIDEL × ASA & RUKA Store — Core Platform (Backend & Expo App)

Full-stack e-commerce core for the **SNIDEL × ASA & RUKA ("Street × Formal")** ecosystem, combining a **Spring Boot 4 Modular Monolith** API and an **Expo Universal (Web + iOS + Android)** storefront.

---

## Ecosystem Links

| Component | Live URL | Hosting / Stack | Repository |
| --- | --- | --- | --- |
| **Editorial Landing Page** | https://snidel-asa-ruka.vercel.app | Vercel (React + Vite) | https://github.com/snidel-asa-ruka-academy/SNIDEL-X-ASA-RUKA-Academy-Product |
| **Backend Store API** | https://snidel-store-api.onrender.com/actuator/health | Render Free Docker (Singapore, 512 MB RAM) | `backend/` (this repo) |
| **Production Database** | TiDB Cloud Starter (`snidel-store`) | AWS Singapore (`ap-southeast-1`, MySQL 8 compatible, TLS) | Flyway `V1`–`V3` in `backend/` |
| **Storefront Web & Mobile** | Expo Universal (`store-app/`) | Expo SDK 58 (Web / iOS / Android) | `store-app/` (this repo) |
| **Only-Staff Admin Portal** | https://snidel-admin-web.vercel.app/login | Vercel (Next.js) | https://github.com/snidel-asa-ruka-academy/snidel-admin-web |

> **Keepalive & Uptime:** An UptimeRobot monitor pings `GET /actuator/health` every 5 minutes to prevent Render Free idle spin-down and collect uptime metrics.

---

## Repository Structure

```text
.
├── .github/workflows/    # Backend CI (Testcontainers, JaCoCo, SpotBugs, Docker) & Frontend CI
├── backend/              # Java 21 + Spring Boot 4.1.2 Modular Monolith (MySQL 8 / TiDB + Flyway)
├── store-app/            # Expo SDK 58 Universal App (Web + iOS + Android, TypeScript strict)
├── docs/                 # Architecture, ERD (14 tables), ADRs, Use Cases, Postman, Progress Ledger
├── infra/                # Local Docker Compose (MySQL 8.4)
├── openapi.yaml          # OpenAPI 3.1.0 contract (42 paths / 52 operations)
├── BE-DB-RULES.md        # Backend & database engineering guardrails
└── FE-RULES.md           # Frontend & mobile engineering guardrails
```

---

## Key Architecture & Features

- **Modular Monolith (`com.snidel.store`):** Acyclic 9-module architecture (`shared`, `identity`, `catalog`, `cart`, `order`, `payment`, `notification`, `admin`, `voice`) with thin controllers and clean module APIs.
- **Dual Authentication & Security Hardening:**
  - **Customers (`CUSTOMER`):** Firebase Auth (Email/Password & Google Sign-In) verified via JWKS and synced to MySQL (`POST /api/v1/auth/sync`), with automatic guest-order merging on verified emails.
  - **Staff & Admin (`STAFF` / `ADMIN`):** Database-backed authentication (`users.password_hash` with BCrypt + HS256 JWT via `POST /api/v1/staff/auth/login`), password rotation (`POST /api/v1/staff/auth/change-password`), and staff provisioning (`POST /api/v1/admin/users`) for the [Admin Portal](https://snidel-admin-web.vercel.app/login).
  - **Hardening:** Fail-fast secret validation (`STAFF_JWT_SECRET` ≥ 32 chars & `SEPAY_SECRET_KEY` required in `prod`), global `LockedAccountFilter` (`423 ACCOUNT_LOCKED` on all protected endpoints), and in-memory `StaffLoginRateLimiter` (10 failed attempts / 15 min → `429 RATE_LIMITED` + `Retry-After`).
- **Payments & Inventory Integrity:** Atomic stock reservation/restoration (`version + 1`, ordered `variant_id`), `Idempotency-Key` protection, `COD` reconciliation, **SePay Sandbox** checkout + HMAC-SHA256 IPN webhook + TTL auto-cancellation + refund limits, and injected `Clock` across services.
- **Storefront (`store-app/`):** Dual-edition lookbook (`1023 · MY SELECT` & `1201 · HOLIDAY`), real-time variant stock, guest & member checkout, cross-platform clipboard copy (`expo-clipboard`), deduplicated `401` token refresh, order tracking, and RFC 9457 `ProblemDetail` error handling.
- **AI Voice Stylist (`voice` module + `/voice-stylist`):**
  - **Pipeline:** **Deepgram `Nova-3`** STT (with **Cloudflare Workers AI Whisper** backend fallback and browser **Web Speech API** fallback) → **Google Gemini (`gemini-3.5-flash-lite`)** structured JSON output grounded in active catalog `slug` and in-stock variants → **ElevenLabs (`eleven_flash_v2_5`)** streaming `audio/mpeg` TTS (`TtsTextSanitizer` + `VoiceRateLimiter` `15 req/min/IP`).
  - **Cross-Platform Audio (Web + Expo Go SDK 58):** Web uses `MediaRecorder`, RMS silence VAD, and barge-in; iOS/Android run natively inside **Expo Go** via `expo-audio` (`.m4a` recording with flattened Android `HIGH_QUALITY` preset + loudspeaker MP3 playback) and `expo-file-system` `File.bytes()` multipart upload for Expo SDK 58 `expo/fetch`.
  - **Interactive Shopping Actions (`X-Voice-Products` & `X-Voice-Action` CORS-exposed URL-encoded JSON headers):**
    - **Mini Product Cards:** Shows up to 3 catalog-verified cards (thumbnail, VND price, edition & stock) under Stylist replies — tap to open `/product/[slug]`.
    - **Auto-Open Product (`OPEN_PRODUCT`):** When the customer confirms opening/viewing a product, waits until AI speech finishes and navigates to `/product/[slug]` (with **Mở ngay** / **Hủy** banner controls).
    - **Direct Add-to-Cart (`ADD_TO_CART`):** Adds verified in-stock variants straight into the member or guest cart when color & size are clearly specified (or only one in-stock variant exists); automatically downgrades to `OPEN_PRODUCT` if ambiguous or out of stock.
    - **Safety & Grounding:** All `slug` and `variantId` values are re-validated against the active catalog snapshot; hallucinated slugs are dropped.
- **Free-Tier Production Tuning:** JVM tuned for 512 MB RAM (`-XX:MaxRAMPercentage=52.0 -XX:MaxMetaspaceSize=128m -Xss256k`), Hikari pool (`max=5`, `min=1`, `keepalive=120s`), and `server.forward-headers-strategy=framework` for accurate client IP detection behind Render's proxy.

---

## Quick Start

### 1. Backend (`backend/`)
Requires **Java 21** and **MySQL 8+** (or Docker via `infra/docker-compose.yml`):

```powershell
cd backend
cp .env.example .env
# Edit .env with local DB credentials (and optional Voice API keys: DEEPGRAM_API_KEY, GEMINI_API_KEY, ELEVENLABS_API_KEY, CLOUDFLARE_*); dev profile supplies local defaults for SEPAY_SECRET_KEY and STAFF_JWT_SECRET
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Run tests & quality gates:

```powershell
cd backend
.\mvnw.cmd verify -B   # Full gate (requires Docker for Testcontainers MySQL 8.4 + JaCoCo check + SpotBugs)
.\mvnw.cmd test -B     # Unit & slice tests only
```

### 2. Storefront (`store-app/`)
Requires **Node.js 22+** and **pnpm 10+**:

```powershell
cd store-app
cp .env.example .env
# EXPO_PUBLIC_API_BASE_URL defaults to https://snidel-store-api.onrender.com (set http://localhost:8080 for local BE)
pnpm install
pnpm web                                   # Run Expo Web on http://localhost:8081
pnpm exec expo start --lan --port 8081     # Test natively on iOS/Android via Expo Go (same Wi-Fi)
```

Type-check, test & web export:

```powershell
cd store-app
pnpm typecheck
pnpm test
pnpm export:web
```

---

## CI/CD

- **Backend CI** ([backend-ci.yml](./.github/workflows/backend-ci.yml)): Runs `mvnw verify -B` (unit, slice, Testcontainers MySQL 8.4, JaCoCo 65%/35% gate, SpotBugs) and builds the Docker image on changes to `backend/**`.
- **Frontend CI** ([frontend-ci.yml](./.github/workflows/frontend-ci.yml)): Runs `pnpm install --frozen-lockfile`, `pnpm typecheck`, `pnpm test`, and `pnpm export:web` on changes to `store-app/**`.

---

## Documentation

- **API Contract (42 paths / 52 ops):** [openapi.yaml](./openapi.yaml)
- **Daily Engineering Report (2026-12-21):** [docs/reports/2026-12-21-session-summary.md](./docs/reports/2026-12-21-session-summary.md)
- **Frontend Handoff Guide:** [docs/frontend-handoff.md](./docs/frontend-handoff.md)
- **Postman Collection v2.1:** [docs/postman/snidel-store-all-apis.postman_collection.json](./docs/postman/snidel-store-all-apis.postman_collection.json)
- **Database ERD & Module Architecture:** [docs/architecture/erd.md](./docs/architecture/erd.md) · [docs/architecture/module-architecture.md](./docs/architecture/module-architecture.md)
- **ADRs (0001–0004):** [docs/adr/](./docs/adr/)
- **Use Cases (`UC001`–`UC046`):** [docs/pm/business-analysis-and-use-cases.md](./docs/pm/business-analysis-and-use-cases.md)
- **Progress Ledger:** [docs/progress-ledger.md](./docs/progress-ledger.md)
