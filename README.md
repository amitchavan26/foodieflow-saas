# FoodieFlow

**A full-stack, location-aware food delivery platform built as a Spring Boot modular monolith with PostgreSQL + PostGIS, Razorpay payment verification, transactional domain events, and a responsive Next.js App Router frontend.**

[![Java](https://img.shields.io/badge/Java-21-orange)]()
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-green)]()
[![Next.js](https://img.shields.io/badge/Next.js-16.5-black)]()
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15-336791)]()
[![PostGIS](https://img.shields.io/badge/PostGIS-3.3-green)]()
[![Flyway](https://img.shields.io/badge/Flyway-V1%E2%80%93V13-CC0200)]()

---

## What It Is

FoodieFlow models an end-to-end multi-role marketplace (**Customer**, **Restaurant Owner**, **Delivery Driver**, and **Platform Admin**) on a strict modular monolith backend (`com.fooddelivery.*`) enforced by ArchUnit tests, paired with a custom-token TypeScript + Tailwind CSS v4 web application (`frontend/`).

Key engineering characteristics:
- **Strict module isolation**: Domain modules communicate through narrow service ports and immutable `AFTER_COMMIT` events in `com.fooddelivery.common.event` rather than cross-module entity or repository imports.
- **Geospatial correctness**: Restaurant discovery, radius filtering, and driver dispatch run directly on PostGIS `GEOGRAPHY(Point, 4326)` columns (`ST_DWithin`, `ST_Distance`) with `FOR UPDATE SKIP LOCKED` concurrency safety.
- **Server-authoritative pricing & payments**: Checkout totals are calculated exclusively from persisted catalog prices in paise (minor currency units), verified in constant time via HMAC-SHA256 (`verify-payment` + webhook deduplication), and protected with IP rate limiting.
- **Accessible, zero-dependency UI design system**: Light/dark WCAG AA CSS tokens, custom focus-trapped dialogs, keyboard-navigable admin tabs, reduced-motion media rules, hydration-safe localStorage stores (`useSyncExternalStore`), and responsive table-to-card views down to `360px`.

---

## Feature Status

### Implemented (Backend + Frontend)
- **Authentication & Role-Safe Onboarding** — `/api/v1/auth/{register,login,logout,me}` issuing JWT (`Authorization: Bearer` for mutations + `HttpOnly; SameSite=Lax` cookie for `GET`/`HEAD`/SSE). Registration is locked to `CUSTOMER`; partner promotion (`RESTAURANT_OWNER`, `DRIVER`) requires admin approval and refreshes cleanly via `/auth/me`.
- **Geospatial Restaurant Discovery** — `GET /api/v1/restaurants` with PostGIS `ST_DWithin` distance ordering, radius selection, escaped 2-character minimum `q` search, `cuisine` filter, Pune default coordinates (`18.5204, 73.8567`) + browser geolocation helper, and "Show all restaurants" fallback. Hidden `PENDING_APPROVAL`/`SUSPENDED`/paused/deleted restaurants return `404`.
- **Customer Ordering, Razorpay Checkout & Live Tracking** — `/restaurants/[id]` grouped menu, single-restaurant cart conflict dialog, server-priced `POST /api/v1/restaurants/{id}/orders`, Razorpay Checkout verification (`POST /api/v1/orders/{orderId}/verify-payment`, rate-limited at 10 req/min/IP) and webhook idempotency (`POST /api/v1/webhooks/razorpay`), `/profile/orders`, cancel/refund trigger (`POST /api/v1/orders/{id}/cancel`), and live SSE + fallback polling on `/orders/[id]/track`.
- **Partner Onboarding Portals** — `/partner/restaurant` and `/partner/driver` accessible application forms with inline + server field-error mapping, geolocation coordinate helper, `PENDING_APPROVAL` status, `REJECTED` reason display + reapply path, `SUSPENDED` handling, and post-approval role refresh via `/auth/me`.
- **Restaurant Owner Dashboard & Live Order Board** — `/owner` (status badge, rejection/suspension reason, storefront pause/resume, profile & 7-day opening hours editor with `closeTime > openTime` validation, location helper, category add/rename/delete stating items become uncategorised, rupees-to-paise capped menu item CRUD, optimistic availability toggle with rollback on failure) and `/owner/orders` (status tabs, visibility-aware 10s polling, `Last updated` timestamp, manual refresh, transition-gated actions, required 300-char reject dialog, assigned driver badge, soundless `New` highlight, `401` handling).
- **Delivery Driver Hub** — `/driver` (ONLINE/OFFLINE toggle, live geolocation watch/pings active strictly while `ONLINE` and page open with `>= 15s` throttling and immediate stop on `OFFLINE`/logout, visible `"Location sharing is on"` status indicator, permission-denied notice + manual coordinate validation, active job card with non-PII delivery fields, `Mark Picked Up` / `Mark Delivered` gated by state, paginated delivery history, visibility-paused 10s polling, `401` handling).
- **Admin Operations Console** — `/admin` (`ROLE_ADMIN`) with keyboard-accessible tabs (`ArrowLeft`/`ArrowRight`/`Home`/`End`, roving `tabIndex`), responsive desktop tables + `< 768px` mobile cards, 2-char search validation, pagination, required 300-char reason dialogs (`reject`, `suspend`, `force-cancel`, `release-driver`) surfacing self/last-admin protection errors clearly, order detail dialog, filterable `admin_audit_logs`, and Metrics tab with CSS horizontal bars and query definitions:
  - **Paid GMV** (`gmvInCents`): `SUM(orders.total_amount_in_cents)` where `created_at` is in `[from, to]`, `paid_at IS NOT NULL`, and `status <> 'CANCELLED'`.
  - **Refunded Total** (`refundedTotalInCents`): `SUM(refunds.amount_in_cents)` where `created_at` is in `[from, to]` and `status = 'PROCESSED'`.
- **Notification Outbox & Bell Inbox** — `V13` `notification_outbox` with `AFTER_COMMIT` `REQUIRES_NEW` listener, unique `(event_id, channel, recipient_user_id)` deduplication, PII-free `IN_APP` Bell dropdown + `/notifications` inbox, `FOR UPDATE SKIP LOCKED` async `EMAIL`/`SMS` processing with exponential backoff (`30s` base, max `5` attempts) and retention purge (`30` days read/sent, `90` days in-app cap).

### Release Verification (Phase 8)
- The scripted API E2E checks in `scripts/e2e.ps1` passed **two consecutive runs** on freshly recreated `fooddelivery_e2e` databases (`runTag=aa308ed1` and `runTag=6d1c652e`, 25/25 assertions each, exit `0`, including real Razorpay `201` order creation). Browser journeys are separate from this API script and were not re-run in this pass.
- Final release audit and merge readiness remain pending.

---

## Screenshots

Captured against clean `fooddelivery_e2e` seeded data at `1280×800`:

| Home (Pune discovery) | Restaurant & Sticky Cart |
|---|---|
| ![Home](docs/screenshots/01-home.png) | ![Restaurant & Cart](docs/screenshots/02-restaurant-cart.png) |

| Customer Order Tracking | Owner Live Order Board |
|---|---|
| ![Order Tracking](docs/screenshots/03-order-tracking.png) | ![Owner Order Board](docs/screenshots/04-owner-orders.png) |

| Driver Dashboard | Admin Console |
|---|---|
| ![Driver Dashboard](docs/screenshots/05-driver-dashboard.png) | ![Admin Console](docs/screenshots/06-admin-console.png) |

---

## Architecture

### Module Boundaries & Event-Driven Flow

```mermaid
flowchart TD
    UI["Next.js 16 App Router (Customer, Owner, Driver, Partner, Admin)"]
    SEC["Spring Security + JwtAuthenticationFilter + RateLimitFilter"]
    subgraph Monolith ["Spring Boot Modular Monolith (ArchUnit Enforced)"]
        USER["user (Auth, Roles, Admin Bootstrap)"]
        REST["restaurant (Storefronts, Menu, Opening Hours, PostGIS Search)"]
        ORD["order (Pricing, State Machine, Lifecycle, SSE Track)"]
        PAY["payment (Razorpay Checkout, Verify HMAC, Webhooks, Refunds)"]
        DEL["delivery (Driver Profiles, PostGIS Dispatch, Pickup/Deliver)"]
        ADM["admin (Approvals, Suspensions, Force-Cancel, Metrics, Audit)"]
        NOTIF["notification (Outbox IN_APP / EMAIL / SMS)"]
        EVT["common.event (Domain Events + AFTER_COMMIT Listener Hooks)"]
    end
    DB[("PostgreSQL 15 + PostGIS 3.3 (Flyway V1, V3–V13)")]
    RZP["Razorpay API (Test Mode)"]

    UI -->|"HTTPS + Bearer JWT / GET Cookie"| SEC
    SEC --> USER & REST & ORD & PAY & DEL & ADM & NOTIF
    ORD & PAY & REST & DEL & ADM -->|"Publish Events"| EVT
    EVT -->|"AFTER_COMMIT + SKIP LOCKED"| DEL & PAY & NOTIF & ORD
    USER & REST & ORD & PAY & DEL & ADM & NOTIF --> DB
    PAY --> RZP
```

**Architecture rules enforced by `ModularMonolithArchitectureTest`**:
- Feature modules (`user`, `restaurant`, `order`, `payment`, `delivery`, `admin`, `notification`) may not import another module's `.domain..` or `.infrastructure..` packages directly.
- Core `common` packages (`persistence`, `exception`, `async`, `event`, `DataSeeder`, `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `RateLimitFilter`) have zero feature-module dependencies.
- Documented pre-existing exceptions in `common`: `DevDataSeeder` (imports `user` & `restaurant` for local dev seeding only) and `CurrentUserService` / `CustomUserDetailsService` (imports `user.domain.UserRepository` & `UserStatus`). See [docs/concurrency.md](docs/concurrency.md) for cross-module lock ordering.

### Order & Delivery State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: Customer creates order
    PENDING_PAYMENT --> PAID: verify-payment HMAC or Razorpay webhook
    PENDING_PAYMENT --> CANCELLED: Customer cancel or Admin force-cancel
    PAID --> ACCEPTED: Owner accepts
    PAID --> CANCELLED: Customer cancel or Owner rejects (reason required, refund initiated)
    ACCEPTED --> PREPARING: Owner starts preparing
    ACCEPTED --> CANCELLED: Admin force-cancel (refund initiated)
    PREPARING --> READY: Owner marks ready (AFTER_COMMIT driver dispatch)
    PREPARING --> CANCELLED: Admin force-cancel (refund initiated)
    READY --> OUT_FOR_DELIVERY: Assigned driver picks up
    READY --> CANCELLED: Admin force-cancel (release driver + refund)
    OUT_FOR_DELIVERY --> DELIVERED: Driver marks delivered
    OUT_FOR_DELIVERY --> CANCELLED: Admin force-cancel (release driver + refund)
    DELIVERED --> [*]
    CANCELLED --> [*]
```

> **Notes**: `PENDING_ACCEPTANCE` remains in `OrderStatus` solely as an unused legacy enum value. If a valid Razorpay payment webhook or `verify-payment` arrives after an order is already `CANCELLED`, payment capture is logged and an automatic refund row (`PENDING`) is recorded and processed asynchronously.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Frontend | Next.js 16.5.1 (App Router, `output: standalone`), React 19.3, TypeScript 5.9, Tailwind CSS v4, Lucide icons |
| Backend | Java 21, Spring Boot 3.4.5, Spring Security, Spring Data JPA, ArchUnit |
| Database & Spatial | PostgreSQL 15, PostGIS 3.3 (`ST_DWithin`, `ST_Distance`), Flyway migrations (`V1`, `V3`–`V13`) |
| Payments | Razorpay Java SDK + Razorpay Checkout.js (test mode, HMAC-SHA256 verification) |
| Testing | JUnit 5, Spring Boot Test, Mockito, ArchUnit, Vitest 4.1, React Testing Library 16.3 |
| CI & Tooling | GitHub Actions (`.github/workflows/backend-ci.yml`, `frontend-ci.yml`), ESLint 9, Docker |

---

## Project Structure

```text
FoodDelivery/
├── backend/
│   ├── src/main/java/com/fooddelivery/
│   │   ├── admin/         # admin operations, audit logs, metrics
│   │   ├── common/        # security, rate limit filter, config, shared events
│   │   ├── delivery/      # driver onboarding, PostGIS dispatch, delivery lifecycle
│   │   ├── notification/  # V13 outbox, inbox API, email/sms dispatch & retention
│   │   ├── order/         # server pricing, state machine, lifecycle, SSE tracking
│   │   ├── payment/       # Razorpay SDK, HMAC verification, webhooks, refunds
│   │   ├── restaurant/    # storefront management, opening hours, menu, spatial search
│   │   └── user/          # JWT auth, user roles, admin bootstrap
│   ├── src/main/resources/db/migration/   # Flyway V1, V3–V13 (immutable)
│   └── build.gradle.kts
├── frontend/
│   ├── src/app/           # /, /login, /register, /restaurants/[id], /orders/[id]/track,
│   │                      # /profile/orders, /notifications, /owner, /owner/orders,
│   │                      # /driver, /partner/restaurant, /partner/driver, /admin
│   ├── src/components/    # Navbar, Checkout, CartDrawer, ui/* accessible primitives
│   ├── src/context/       # Hydration-safe CartContext
│   ├── src/lib/           # Typed API client, auth token helpers, format & currency utils
│   └── src/__tests__/     # Vitest + Testing Library suites (15 files, 63 tests)
├── docs/                  # architecture.md, concurrency.md, database.md, system-design.md, screenshots/
├── scripts/               # e2e.ps1, simulate-payment.ps1
└── .github/workflows/
```

---

## Quick Start (Windows PowerShell)

> **Profile safety**: The default Spring profile seeds no test data. Activate `dev` explicitly (`$env:SPRING_PROFILES_ACTIVE = "dev"`) only for local development. Production deployments use `SPRING_PROFILES_ACTIVE=prod` with environment-variable secrets only.
>
> Frontend Docker builds require `NEXT_PUBLIC_API_URL` as a build argument; set it to the API base URL for the image's deployment environment.

1. **Start PostgreSQL + PostGIS (`foodieflow-db`) and create isolated databases**:
   ```powershell
   docker exec foodieflow-db psql -U postgres -c "CREATE DATABASE fooddelivery;"
   docker exec foodieflow-db psql -U postgres -c "CREATE DATABASE fooddelivery_test;"
   ```

2. **Configure local environment variables (`backend/application-dev.yaml.example` -> `backend/src/main/resources/application-dev.yaml`, gitignored)**:
   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "dev"
   $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/fooddelivery"
   $env:SPRING_JPA_HIBERNATE_DDL_AUTO = "validate"
   $env:JWT_SECRET = "<local-256-bit-secret>"
   $env:RAZORPAY_KEY_ID = "<razorpay-test-key-id>"
   $env:RAZORPAY_KEY_SECRET = "<razorpay-test-key-secret>"
   $env:RAZORPAY_WEBHOOK_SECRET = "<razorpay-webhook-secret>"
   ```
   Local runs listen on `:8081` (`application.yaml`, optional `DB_USERNAME`/`DB_PASSWORD` defaulting to `postgres`). Production (`SPRING_PROFILES_ACTIVE=prod`, `application-prod.yaml`, and `backend/Dockerfile`) listens on `${PORT:8080}` and requires `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `JWT_SECRET`, and `RAZORPAY_*` (plus optional `APP_ADMIN_BOOTSTRAP_EMAIL` / `APP_ADMIN_BOOTSTRAP_PASSWORD`).

3. **Run backend tests against `fooddelivery_test`** (`backend/build.gradle.kts` isolates `SPRING_DATASOURCE_URL` to `fooddelivery_test` and sets `APP_SCHEDULING_ENABLED=false` + fake test secrets):
   ```powershell
   Set-Location backend
   .\gradlew.bat clean test
   ```

4. **Run frontend checks & start both apps**:
   ```powershell
   # Terminal 1: Backend API on :8081
   Set-Location backend
   .\gradlew.bat bootRun
   ```
   ```powershell
   # Terminal 2: Frontend checks & dev server on :3000
   Set-Location frontend
   npm run lint
   npx tsc --noEmit
   npm test
   npm run build
   npm audit --omit=dev
   npm run dev
   ```
   Seeded local `dev` accounts (`DevDataSeeder`; see `DevDataSeeder.java` for local credentials): `customer@test.com`, `owner@test.com`, `admin@test.com`.

5. **Simulate a local Razorpay payment webhook or run the scripted API E2E (from repo root)**:
   ```powershell
   .\scripts\simulate-payment.ps1 -OrderId <order-uuid> -RazorpayOrderId <order_rzp_id> -AmountInCents <total-paise>
   # Or run the full API E2E against :8081 (requires RAZORPAY_WEBHOOK_SECRET, E2E_ADMIN_EMAIL, E2E_ADMIN_PASSWORD):
   .\scripts\e2e.ps1 -BaseUrl "http://localhost:8081"
   ```

---

## Test Strategy & Previously Recorded Results

The results below were recorded during earlier validation; they were not re-run in this consistency pass unless stated explicitly.

| Suite | Scope | Previously Recorded Result |
|---|---|---|
| **Backend JUnit Suite (`.\gradlew.bat clean test`)** | **21 classes** on PostgreSQL 15 + PostGIS 3.3 (`fooddelivery_test`): ArchUnit boundaries, order state machine & service unit tests, payment HMAC/webhook/refunds, search & verify-payment, lifecycle, PostGIS dispatch concurrency, admin operations & security reflection, notification outbox & concurrency | Previously recorded: **93 tests (21 classes), 0 failed, 0 errors**; not re-run in this pass |
| **Frontend Lint & Types** | ESLint (`eslint-config-next`) + `npx tsc --noEmit` | **Passed** (`0` lint errors/warnings, `0` TS errors) |
| **Frontend Unit & Component (`vitest`)** | Hydration safety (`hydrateRoot`), WCAG CSS token contrast, heading order & label coverage on every page, cart/checkout, customer order tracking, owner board & menu/hours, driver GPS throttle & states, partner onboarding, admin tabs/dialogs/cards | **15 files, 63 tests passed (`npm test`)** |
| **Frontend Production Build & Audit** | `next build` + `npm audit --omit=dev` | **Passed** (16 routes built, `0` production vulnerabilities) |
| **Live API E2E (`scripts/e2e.ps1`, `fooddelivery_e2e`)** | Order/payment/delivery, Razorpay order creation, webhook HMAC & replay idempotency, notifications, and negative auth/tenancy/role checks (browser journeys not part of this script) | **Passed** on 2 fresh `fooddelivery_e2e` runs (`runTag=aa308ed1` and `runTag=6d1c652e`, 25/25 PASS each) |

---

## Verified Bugs Caught & Fixed During Development

1. **Webhook signature verification & idempotency**: Early webhook handling risked accepting forged or replayed payloads; hardened `PaymentWebhookController` + `RazorpayPaymentGateway` to compute constant-time HMAC-SHA256 against `X-Razorpay-Signature`, persist `webhook_event_logs` for event deduplication, validate paid amount & `INR` currency, and trigger refunds when valid payments arrive for already-cancelled orders.
2. **Unpaid-order lifecycle bypass**: Prevented owners from accepting or preparing `PENDING_PAYMENT` orders by locking transitions inside `OrderStateMachine` (`PAID -> ACCEPTED -> PREPARING -> READY`) with conditional `UPDATE ... WHERE status = :expected` queries and filtering unpaid orders out of owner endpoints.
3. **Flyway migration drift vs JPA entities**: Validated entity column types, check constraints, and indexes against Flyway `V1` and `V3`–`V13` under `spring.jpa.hibernate.ddl-auto=validate` (`V7__align_schema_with_entities.sql` and subsequent migrations), ensuring startup fails immediately on any schema mismatch.
4. **Tests wiping the local dev database**: Configured Gradle's `test` task in `backend/build.gradle.kts` to bind `SPRING_DATASOURCE_URL` explicitly to `jdbc:postgresql://localhost:5432/fooddelivery_test` with isolated test-only credentials so running `.\gradlew.bat test` never touches the `fooddelivery` development database.
5. **Driver dispatch race & cross-module lock deadlock**: Fixed concurrent driver double-assignment across simultaneous `OrderReadyEvent` and driver availability/location updates using PostGIS `ST_DWithin` + `FOR UPDATE SKIP LOCKED`, enforcing deterministic lock ordering ([docs/concurrency.md](docs/concurrency.md)) verified by 20-thread concurrency tests (`DispatchAndConcurrencyIntegrationTest`).
6. **Notification retry-cap test miscount (`NotificationIntegrationTest`)**: `verify(emailSender, times(5)).send(any(), ...)` reported `"Wanted 5 times but was 6 times"`; `ArgumentCaptor` + per-run DB inspection proved it was a test isolation bug rather than an off-by-one production retry cap — Scenario 1's `markPaid` had enqueued an `ORDER_PAID` `EMAIL` row that remained `PENDING` in `notification_outbox` without resetting `emailSender` before Scenario 4, adding 1 extra call on run 1 while `RETRY_CAP_1` stopped cleanly at 5 attempts.

---

## Known Limitations

- **Notification delivery & providers**: Notifications are written after commit in a separate `REQUIRES_NEW` transaction (`@TransactionalEventListener(AFTER_COMMIT)` — best-effort rather than a same-transaction transactional outbox; a process crash between business commit and listener execution loses the notification). `EmailSender` and `SmsSender` currently use logging-only implementations (`LoggingEmailSender` / `LoggingSmsSender`, configured via `app.notifications.{email,sms}.provider=log`) that mask recipient addresses and do not deliver external emails or SMS messages.
- **Resuming a pending payment is not implemented**: If a customer closes Razorpay Checkout on a `PENDING_PAYMENT` order, they cannot re-open Checkout for that order (they can cancel the pending order and place a new order).
- **Opening hours are informational only**: Restaurant opening hours (`restaurant_opening_hours`) are stored, editable by owners, and rendered on storefronts, but are not enforced to block ordering when closed.
- **JWT is stored in `localStorage`**: The frontend stores the bearer JWT in `localStorage` (`foodieflow_jwt`) for authenticated SPA mutations alongside the `HttpOnly; SameSite=Lax` cookie used for `GET`/`HEAD`/SSE; any XSS vulnerability could access `localStorage` (mitigated by strict React escaping without `dangerouslySetInnerHTML`).
- **Verify-payment with a real Razorpay payment was verified manually by the owner only**: End-to-end checkout against a live Razorpay test-mode transaction was verified manually by the repository owner only; automated CI and integration tests verify HMAC-SHA256 signature verification against test secrets.
  - _Owner manual verification record (to fill):_ Date: `YYYY-MM-DD` | Razorpay Payment ID: `pay_xxxxxxxxxxxxxx` | Notes: `<fill after manual live checkout>`
- **Operational constraints**:
  - `RESTAURANT_OWNER` and `DRIVER` accounts cannot place customer orders (`POST /api/v1/restaurants/{id}/orders` is `CUSTOMER`-only).
  - Stuck `READY` or `OUT_FOR_DELIVERY` deliveries have no automated driver timeout; admins resolve them via `release-driver` or `force-cancel`.
  - Restaurants with `NULL` PostGIS location cannot be auto-dispatched and remain `READY`.
  - Only the latest driver coordinate (`current_location`) is persisted; customers see a 3-decimal coarse coordinate strictly while `OUT_FOR_DELIVERY`.
  - Refunds on simulated local payments (`scripts/simulate-payment.ps1`) hit Razorpay's test API and safely record `FAILED` with bounded retries until tested with a real test-mode capture ID; live `POST /api/v1/restaurants/{id}/orders` calls against external Razorpay return `502` if dev Razorpay keys are rejected, and succeeded (`201`) in the latest `scripts/e2e.ps1` runs with valid test-mode keys in `application-dev.yaml`.
  - CSRF is disabled because mutating endpoints require `Authorization: Bearer` headers while the `HttpOnly; SameSite=Lax` cookie applies only to `GET`/`HEAD` requests.

---

## Roadmap

1. **Phase 8 (in progress)**: Scripted PowerShell API E2E (`scripts/e2e.ps1`) passed on fresh `fooddelivery_e2e`; final release audit, JUnit/Vitest re-runs on the release commit, and merge to `main` remain pending.
2. **Post-MVP Hardening**: Same-transaction `notification_outbox` persistence, pluggable SMTP/SES + Twilio providers, pending-payment checkout resumption, automated driver assignment timeout/re-dispatch, and opening-hour checkout enforcement.
