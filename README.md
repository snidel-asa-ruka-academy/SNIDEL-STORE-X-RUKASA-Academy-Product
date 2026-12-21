# SNIDEL × ASA & RUKA Store — Core Platform (Backend & Expo App)

Full-stack e-commerce core for the **SNIDEL × ASA & RUKA ("Street × Formal")** ecosystem, combining a **Spring Boot 4 Modular Monolith** API and an **Expo Universal (Web + iOS + Android)** storefront.

---

## Ecosystem Links

| Component | Live URL | Repository |
| --- | --- | --- |
| **Editorial Landing Page** | https://snidel-asa-ruka.vercel.app | https://github.com/snidel-asa-ruka-academy/SNIDEL-X-ASA-RUKA-Academy-Product |
| **Backend Store API (Render + TiDB Cloud)** | https://snidel-store-api.onrender.com/actuator/health | `backend/` (this repo) |
| **Storefront Web & Mobile** | Expo Universal (`store-app/`) | `store-app/` (this repo) |
| **Only-Staff Admin Portal** | https://snidel-admin-web.vercel.app/login | https://github.com/snidel-asa-ruka-academy/snidel-admin-web |

---

## Repository Structure

```text
.
├── backend/              # Java 21 + Spring Boot 4.1.2 Modular Monolith (MySQL 8.4 + Flyway)
├── store-app/            # Expo SDK 58 Universal App (Web + iOS + Android, TypeScript strict)
├── docs/                 # Architecture, ERD (14 tables), ADRs, Use Cases, Progress Ledger
├── infra/                # Local Docker Compose (MySQL 8.4)
├── openapi.yaml          # OpenAPI 3.1.0 contract (single source of truth)
├── BE-DB-RULES.md        # Backend & database engineering guardrails
└── FE-RULES.md           # Frontend & mobile engineering guardrails
```

---

## Key Architecture & Features

- **Modular Monolith (`com.snidel.store`):** Acyclic 8-module architecture (`shared`, `identity`, `catalog`, `cart`, `order`, `payment`, `notification`, `admin`) enforced with thin controllers and clean module APIs.
- **Dual Authentication:**
  - **Customers (`CUSTOMER`):** Firebase Auth (Email/Password & Google Sign-In) verified via JWKS and synced to MySQL (`POST /api/v1/auth/sync`), with automatic guest-order merging on verified emails.
  - **Staff & Admin (`STAFF` / `ADMIN`):** Isolated database-backed authentication (`users.password_hash` with BCrypt + HS256 JWT issued via `POST /api/v1/staff/auth/login`) for the dedicated [Admin Portal](https://snidel-admin-web.vercel.app/login).
- **Payments & Inventory Integrity:** Atomic stock reservation/restoration (`version + 1`, ordered `variant_id`), `Idempotency-Key` protection, `COD` reconciliation, and **SePay Sandbox** checkout + HMAC-SHA256 IPN webhook + TTL auto-cancellation + refund limits.
- **Storefront (`store-app/`):** Dual-edition lookbook (`1023 · MY SELECT` & `1201 · HOLIDAY`), real-time variant stock, guest & member checkout, order tracking, and RFC 9457 `ProblemDetail` error handling.

---

## Quick Start

### 1. Backend (`backend/`)
Requires **Java 21** and **MySQL 8+** (or Docker via `infra/docker-compose.yml`):

```powershell
cd backend
cp .env.example .env
.\mvnw.cmd spring-boot:run
```

Run tests & quality gates:

```powershell
cd backend
.\mvnw.cmd test
```

### 2. Storefront (`store-app/`)
Requires **Node.js 22+** and **pnpm**:

```powershell
cd store-app
cp .env.example .env
pnpm install
pnpm web          # Run Expo Web on http://localhost:8081
```

Type-check & test:

```powershell
cd store-app
pnpm exec tsc --noEmit
pnpm test
```

---

## Documentation

- **API Contract:** [openapi.yaml](./openapi.yaml)
- **Database ERD & Module Architecture:** [docs/architecture/erd.md](./docs/architecture/erd.md) · [docs/architecture/module-architecture.md](./docs/architecture/module-architecture.md)
- **Use Cases (`UC001`–`UC046`):** [docs/pm/business-analysis-and-use-cases.md](./docs/pm/business-analysis-and-use-cases.md)
- **Progress Ledger:** [docs/progress-ledger.md](./docs/progress-ledger.md)
