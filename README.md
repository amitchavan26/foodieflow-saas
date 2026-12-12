# 🍕 FoodieFlow

**A location-aware food delivery platform with secure authentication, geospatial restaurant discovery, and real payment processing.**

[![Java](https://img.shields.io/badge/Java-21-orange)]()
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-green)]()
[![Next.js](https://img.shields.io/badge/Next.js-16-black)]()
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15-336791)]()
[![PostGIS](https://img.shields.io/badge/PostGIS-3.3-green)]()
[![Docker](https://img.shields.io/badge/Docker-Ready-2496ED)]()

## Current status

### Implemented
- **Authentication & role-safe registration** — `/api/v1/auth/{register,login,logout}` with JWT (`HttpOnly`, `SameSite=Lax` cookie + response body, `Secure` configurable via `app.cookie.secure`), `GET /api/v1/auth/me`, and registration locked to `CUSTOMER`.
- **Geospatial restaurant discovery & storefront details** — PostGIS `ST_DWithin` nearby search with optional `q` (2+ chars, escaped LIKE) and `cuisine` filters plus `distanceMeters` (`GET /api/v1/restaurants?lat=&lng=&radiusMeters=&q=&cuisine=`), public restaurant detail (`GET /api/v1/restaurants/{id}` with categories, hours, and available items), and available menu items (`GET /api/v1/restaurants/{id}/menu-items`), hiding `PENDING_APPROVAL`/`SUSPENDED`/paused/deleted restaurants (`404`).
- **Restaurant onboarding & owner management** — `POST /api/v1/restaurants/onboard` (`CUSTOMER`, one restaurant per owner via `uq_restaurants_owner_active`), `GET /api/v1/restaurants/onboard/status`, `RestaurantOnboardingService.approveRestaurant`, and `/api/v1/owner/restaurants/**` (profile/hours/coordinates update, pause/resume, category & menu item CRUD with `RestaurantAccessService` `404` tenancy checks).
- **Server-priced order creation & Razorpay checkout verification** — `POST /api/v1/restaurants/{id}/orders` (`CUSTOMER`-only) computes totals from catalog prices (capped by `app.orders.max-total-cents`, default `1000000` paise) and initializes a Razorpay order via env-configured API keys. `POST /api/v1/orders/{orderId}/verify-payment` (`CUSTOMER`-only, Bearer required, rate-limited) verifies `<pspOrderId>|<paymentId>` HMAC-SHA256 in constant time against the stored PSP order id and delegates to the same `markPaid` service path as the webhook.
- **Verified Razorpay webhook & idempotency** — `POST /api/v1/webhooks/razorpay` validates `X-Razorpay-Signature` (HMAC-SHA256), deduplicates by event ID, verifies amount & `INR` currency, stores `psp_payment_id` and `paid_at`, initiates a refund if a valid payment arrives for an already-`CANCELLED` order, and transitions `PENDING_PAYMENT` → `PAID`.
- **Order lifecycle, refunds & SSE tracking** — `GET /api/v1/orders/my-orders`, `GET /api/v1/orders/{id}`, `POST /api/v1/orders/{orderId}/cancel`, and `GET /api/v1/orders/{id}/track` for customers, plus `/api/v1/owner/restaurants/{restaurantId}/orders` (`list`, `accept`, `reject`, `preparing`, `ready`) for owners. Concurrency-safe conditional transitions emit cross-module events (`com.fooddelivery.common.event`) and `AFTER_COMMIT` SSE updates, while rejections/paid cancellations record `refunds` processed `AFTER_COMMIT` via `PaymentGateway.refund` with bounded retries. `PENDING_ACCEPTANCE` remains an unused legacy enum value.
- **Driver onboarding, PostGIS dispatch & delivery tracking** — `POST /api/v1/driver/onboard` (`CUSTOMER`-only, `PENDING_APPROVAL`), `GET /api/v1/driver/onboard/status`, `DriverOnboardingService.approveDriver` (promotes role via `UserAccountPort`), and `ROLE_DRIVER` endpoints (`/api/v1/driver/profile`, `PATCH /availability`, `POST /location`, `GET /orders`, `POST /orders/{orderId}/{pickup,deliver}`). On `OrderReadyEvent` (`AFTER_COMMIT`), PostGIS `ST_DWithin`/`ST_Distance` with `FOR UPDATE SKIP LOCKED` assigns the nearest `ONLINE` driver (fresh location within `app.dispatch.location-max-age-seconds=300` and within `app.dispatch.max-distance-meters=15000`; deterministic tie-break: `available_since ASC`, then `id ASC`), with scheduled retries and immediate dispatch when drivers go `ONLINE` or ping location. `GET /api/v1/orders/{orderId}/delivery` exposes driver first name, vehicle type, delivery status, and coarse location (3 decimals) only while `OUT_FOR_DELIVERY`.
- **Admin endpoints & operations console** — `ROLE_ADMIN`-protected `/api/v1/admin/**` APIs and `/admin` console for restaurant approval/rejection (`REJECTED` keeps `rejection_reason` visible and allows reapplying)/suspension/reinstatement, driver approval/suspension/reinstatement (preserving active deliveries unless admin intervenes), user search/suspend/activate (protecting admins and self), order monitoring (`force-cancel` with paid-order refund + driver release, `release-driver` on assigned `READY` orders to re-dispatch), append-only `admin_audit_logs` written atomically with every mutation, and platform metrics (`/admin/metrics` + `/admin` Metrics tab). Production bootstrap runs via `APP_ADMIN_BOOTSTRAP_EMAIL` and `APP_ADMIN_BOOTSTRAP_PASSWORD` (`>= 12` chars, create-if-absent only).
  - **Admin Metrics definitions**:
    - `Paid GMV` (`gmvInCents`): `SUM(orders.total_amount_in_cents)` for orders created in `[from, to]` where `paid_at IS NOT NULL AND status <> 'CANCELLED'` (unpaid and cancelled orders are excluded).
    - `Refunded Total` (`refundedTotalInCents`): `SUM(refunds.amount_in_cents)` for refunds created in `[from, to]` where `status = 'PROCESSED'`; `PENDING` and `FAILED` refunds (such as simulated local webhook failures) are excluded until processed.
    - Console cards & breakdowns displayed on `/admin` Metrics tab: **Paid GMV**, **Refunded Total**, **Active Restaurants** (current non-deleted `ACTIVE`), **Online Drivers** (current `ONLINE`), **Busy Drivers** (current `BUSY`), **Orders by Status** (created within `[from, to]`), and **Users by Role** (current non-deleted users).
- **Notifications (`notification_outbox` via `V13`)** — `com.fooddelivery.notification` listens `@TransactionalEventListener(AFTER_COMMIT)` to domain events in `com.fooddelivery.common.event` and writes to `notification_outbox` in a separate `REQUIRES_NEW` transaction with unique `(event_id, channel, recipient_user_id)` idempotency. `IN_APP` rows are available immediately via `GET /api/v1/notifications`, `GET /api/v1/notifications/unread-count`, `POST /api/v1/notifications/{id}/read`, and `POST /api/v1/notifications/read-all` (strictly user-scoped, plain-text content without PII, size capped at 50) plus the Navbar Bell dropdown and `/notifications` inbox page. `EMAIL` (enabled by default for `ORDER_PAID`, `ORDER_DELIVERED`, `ORDER_REJECTED`, `RESTAURANT_REJECTED`, `ORDER_CANCELLED`, `REFUND_PROCESSED`, `REFUND_FAILED`) and `SMS` (off by default) are dispatched asynchronously via `FOR UPDATE SKIP LOCKED` with exponential backoff, max attempts (`app.notifications.max-attempts=5`), and retention purging (`30` days read/sent, `90` days max in-app).
- **Database schema migrations** — Flyway migrations `V1`–`V13` validated against PostgreSQL 15 + PostGIS 3.3 (`hibernate.ddl-auto=validate`). See [docs/concurrency.md](docs/concurrency.md) for table lock ordering across modules.
- **Customer frontend foundation & Vitest test suite (Phase 7a)** — CSS-variable design tokens (light & `prefers-color-scheme: dark`, WCAG AA contrast, reduced-motion, system fonts), reusable UI primitives (`src/components/ui/*` including accessible `Dialog` focus trap & `Toast`), responsive `Navbar` with mobile menu, geolocation/Pune default (`NEXT_PUBLIC_DEFAULT_LAT`/`LNG`, default `18.5204, 73.8567`) + search/cuisine/`Show all restaurants` fallback on `/`, grouped menu + cart conflict dialog + `verify-payment` checkout on `/restaurants/[id]`, live SSE/polling tracking on `/orders/[id]/track`, `/profile/orders`, `/login`, `/register`, `/notifications`, and a Vitest + Testing Library suite (`npm test`).

### Planned
- Frontend visual polish & tests for owner, driver, admin, and partner pages (Phase 7b)
- Final scripted end-to-end verification and production readiness docs (Phase 8)

### Known limitations
- **Resuming a pending payment is not implemented**: If a customer dismisses or exits Razorpay Checkout on a `PENDING_PAYMENT` order, they cannot re-open Checkout later for that same order (they can cancel the pending order and reorder).
- **Notification delivery & providers**: Notifications are written `@TransactionalEventListener(AFTER_COMMIT)` in a separate `REQUIRES_NEW` transaction (best-effort rather than a same-transaction transactional outbox; a process crash between business commit and listener execution loses the notification). `EmailSender` and `SmsSender` currently use logging-only implementations (`LoggingEmailSender` / `LoggingSmsSender`, selected via `app.notifications.{email,sms}.provider=log`) that mask recipient addresses and log no bodies. Enabling real external delivery requires adding provider SDKs/HTTP clients implementing `EmailSender`/`SmsSender` with provider API credentials, verified sender identities, and delivery-webhook/bounce handling.
- `RESTAURANT_OWNER` and `DRIVER` accounts cannot place orders (`POST /api/v1/restaurants/{id}/orders` is `CUSTOMER`-only).
- There is no automatic driver decline or timeout flow; stuck `READY` or `OUT_FOR_DELIVERY` orders require manual admin resolution via `POST /api/v1/admin/orders/{id}/release-driver` (`READY` only) or `POST /api/v1/admin/orders/{id}/force-cancel` (any non-terminal order, including `OUT_FOR_DELIVERY`).
- Admin JWT tokens have the same configurable lifetime (`app.jwt.expiration`, default 24h) as regular user tokens (account suspension still takes effect immediately via per-request DB status checks).
- Driver location privacy & retention: only the latest driver coordinate (`current_location`, `last_location_at`) is stored (no historical bread-crumbing). Drivers see only customer first name, delivery address, restaurant name/address, total, and status (no email or phone); customers see only driver first name, vehicle type, delivery status, and a 3-decimal coarse coordinate strictly while `OUT_FOR_DELIVERY`.
- Restaurants with `NULL` PostGIS `location` cannot be dispatched and remain `READY`.
- **Opening hours are informational only**: `restaurant_opening_hours` are stored, editable, and displayed on storefronts, but are not yet enforced when placing orders.
- **JWT is stored in `localStorage`**: The frontend stores the bearer JWT in `localStorage` (`foodieflow_jwt`) for SPA API calls alongside the `HttpOnly; SameSite=Lax` cookie used for `GET`/`HEAD`/SSE; any XSS vulnerability could read `localStorage` (mitigated by strict React text rendering without `dangerouslySetInnerHTML`).
- **Real Razorpay checkout (`verify-payment`) manual verification**: End-to-end checkout against a live Razorpay test-mode transaction was verified manually by the repository owner only; automated CI and local E2E scripts verify HMAC-SHA256 signature verification against test secrets.
  - _Owner manual verification record (to fill):_ Date: `YYYY-MM-DD` | Razorpay Payment ID: `pay_xxxxxxxxxxxxxx` | Notes: `<fill after manual live checkout>`
- Razorpay webhooks with mismatched paid amount or currency remain unpaid and are NOT auto-refunded (logged as warnings and recorded in `webhook_event_logs`).
- Refunds triggered against simulated/fake Razorpay payment IDs (such as local E2E runs via `scripts/simulate-payment.ps1`) hit Razorpay's test API and safely record `FAILED` with bounded retries instead of failing HTTP requests; a real `PROCESSED` Razorpay refund requires a live test-mode capture payment ID.
- The `dev` profile activates `DevDataSeeder` (seeding known-password local accounts including `admin@test.com`, `owner@test.com`, and `customer@test.com`) and must never be used in production; production runs use `SPRING_PROFILES_ACTIVE=prod` (configured in `backend/Dockerfile`) with env-only secrets and optional one-time `APP_ADMIN_BOOTSTRAP_*`.
- CSRF is disabled because mutating requests require an explicit `Authorization: Bearer` JWT (while the `HttpOnly; SameSite=Lax` cookie is accepted for `GET`/`HEAD` only, e.g. SSE); `app.cookie.secure` defaults to `false` for local HTTP and is `true` in `prod`.

## 🔗 Live Demo

The hosted demo is currently offline; the project runs locally (see "Running locally").

## ✨ Features

- **Geospatial discovery** — find restaurants within a radius using PostGIS spatial queries.
- **JWT authentication** — registration creates customers only, and login issues a JWT (restaurant owner and admin roles exist in the schema but have no onboarding endpoints yet).
- **Menu & cart flow** — browse available items, build a cart, and submit a delivery order.
- **Payment checkout** — server-created Razorpay orders + official Razorpay Checkout (test mode).
- **Reliable persistence** — PostgreSQL with Flyway migrations and seeded demo data.
- **Background processing** — Spring application events with async, retry-backed order handling.
- **Containerized delivery** — multi-stage Docker builds for both services.
- **Cloud deployment** — deployed on Render with a managed PostgreSQL database.

## 🏗️ Architecture

Modular monolith — one deployable backend, organized by business domain.

             ┌──────────────────────────┐
             │   Next.js (App Router)   │
             │  Cart / Auth / Checkout  │
             └────────────┬─────────────┘
                          │ HTTPS + JWT
             ┌────────────▼─────────────┐
             │      Spring Boot API     │
             │  user / restaurant /     │
             │  order / payment         │
             └─────┬──────────────┬─────┘
                   │              │
                   │              │
          ┌────────▼──────┐  ┌────▼─────────────┐
          │ PostgreSQL    │  │ Razorpay API     │
          │ + PostGIS     │  │ (test mode)      │
          │ + Flyway      │  └──────────────────┘
          └───────────────┘


### Why a modular monolith?
It keeps transactional boundaries simple while the domain packages (`user`, `restaurant`, `order`, `payment`) stay decoupled, so services can be extracted later without rewriting business logic.

### Architecture notes
Enforced by `ModularMonolithArchitectureTest` (ArchUnit): feature modules cannot access other modules' `.domain..` or `.infrastructure..` packages directly, and core `common` packages (`persistence`, `exception`, `async`, `event`, `DataSeeder`, `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `RateLimitFilter`) have no feature-module dependencies. Cross-module domain events live in `com.fooddelivery.common.event` so downstream modules can subscribe without importing another module's `.domain` package. Known pre-existing exceptions in `common`:
- `common.config.DevDataSeeder` imports `user` and `restaurant` to seed local dev fixtures.
- `common.security.CurrentUserService` and `common.security.CustomUserDetailsService` import `user` (`UserRepository`, `UserStatus`).

## 🧰 Tech Stack

| Layer | Technology |
|---|---|
| Frontend | Next.js, React, TypeScript, Tailwind CSS |
| Backend | Java 21, Spring Boot, Spring Security |
| Database | PostgreSQL 15, PostGIS, Hibernate/JPA |
| Migrations | Flyway |
| Payments | Razorpay (Java SDK + Checkout.js) |
| Auth | JWT, BCrypt password hashing |
| Delivery | Docker, Render, GitHub Actions |

## 📁 Project Structure
foodieflow-saas/
├── backend/
│ ├── src/main/java/com/fooddelivery/
│ │ ├── common/ # security, config, shared utilities
│ │ ├── user/ # domain, API, persistence
│ │ ├── restaurant/ # menu + geospatial search
│ │ ├── order/ # order lifecycle + events
│ │ └── payment/ # provider integration
│ ├── src/main/resources/db/migration/
│ ├── Dockerfile
│ └── build.gradle.kts
├── frontend/
│ ├── src/app/ # App Router pages
│ ├── src/components/ # Cart, Checkout, Auth UI
│ ├── src/context/ # Cart state
│ ├── src/lib/api.ts # typed API client
│ └── Dockerfile
└── .github/workflows/


## 🔌 Core Endpoints

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/auth/register` | Create an account |
| POST | `/api/v1/auth/login` | Obtain a JWT |
| GET | `/api/v1/restaurants?lat=&lng=&radiusMeters=&q=&cuisine=` | Nearby or filtered restaurants |
| POST | `/api/v1/restaurants/{id}/orders` | Create order + payment session |
| POST | `/api/v1/orders/{id}/verify-payment` | Verify Razorpay checkout signature |
| POST | `/api/v1/orders/{id}/cancel` | Customer cancels own unpaid/paid order |
| GET | `/api/v1/owner/restaurants/{id}/orders` | Owner paid order board |
| POST | `/api/v1/owner/restaurants/{id}/orders/{orderId}/{accept\|reject\|preparing\|ready}` | Owner order lifecycle transitions |
| POST | `/api/v1/driver/onboard` | Customer applies as delivery driver |
| PATCH / POST | `/api/v1/driver/{availability,location}` | Driver availability toggle and latest GPS ping |
| POST | `/api/v1/driver/orders/{orderId}/{pickup\|deliver}` | Driver pickup and delivery transitions |
| GET | `/api/v1/orders/{id}/delivery` | Customer delivery partner & coarse location view |
| GET / POST | `/api/v1/admin/restaurants/**` | Admin restaurant list, approve, reject, suspend, reinstate |
| GET / POST | `/api/v1/admin/drivers/**` | Admin driver list, approve, suspend, reinstate |
| GET / POST | `/api/v1/admin/users/**` | Admin user search, suspend, activate |
| GET / POST | `/api/v1/admin/orders/**` | Admin order monitor, detail, force-cancel, release-driver |
| GET | `/api/v1/admin/{metrics,audit-logs}` | Windowed platform metrics and append-only audit logs |
| GET / POST | `/api/v1/notifications/**` | Authenticated user in-app notifications, unread count, mark read / read-all |

## 💻 Running locally (Windows PowerShell)

> **Note:** The default Spring profile is safe (no test data seeded). Activate `dev` explicitly (`$env:SPRING_PROFILES_ACTIVE = "dev"`) to load `application-dev.yaml` and `DevDataSeeder`. Deployments must use `SPRING_PROFILES_ACTIVE=prod` with environment-variable secrets only.

1. Ensure PostgreSQL + PostGIS (`foodieflow-db`) is running and create the local databases:
   ```powershell
   docker exec foodieflow-db psql -U postgres -c "CREATE DATABASE fooddelivery;"
   docker exec foodieflow-db psql -U postgres -c "CREATE DATABASE fooddelivery_test;"
   ```

2. Copy `backend/application-dev.yaml.example` to `backend/src/main/resources/application-dev.yaml` (gitignored) and fill in local values, and export the active `dev` profile (or all required environment variables) in PowerShell:
   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "dev"
   $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/fooddelivery"
   $env:SPRING_JPA_HIBERNATE_DDL_AUTO = "validate"
   $env:JWT_SECRET = "<local-256-bit-secret>"
   $env:RAZORPAY_KEY_ID = "<razorpay-test-key-id>"
   $env:RAZORPAY_KEY_SECRET = "<razorpay-test-key-secret>"
   $env:RAZORPAY_WEBHOOK_SECRET = "<razorpay-webhook-secret>"
   ```

3. Run backend tests (tests require only the `foodieflow-db` container and the `fooddelivery_test` database; the Gradle `test` task already sets `SPRING_DATASOURCE_URL` and fake test-only secrets):
   ```powershell
   Set-Location backend
   ./gradlew clean test
   ```

4. Copy `frontend/.env.example` to `frontend/.env.local` if desired (defaults to Pune `18.5204, 73.8567` and `http://localhost:8081/api/v1`), then run frontend checks (`npm test`, `npm run lint`, `npx tsc --noEmit`, `npm run build`) and start the backend and frontend:
   ```powershell
   Set-Location backend
   ./gradlew bootRun
   ```
   ```powershell
   Set-Location frontend
   npm test
   npm run dev
   ```

5. Simulate a Razorpay payment webhook locally (with `$env:RAZORPAY_WEBHOOK_SECRET` set):
   ```powershell
   ./scripts/simulate-payment.ps1 -OrderId <order-uuid> -RazorpayOrderId <order_rzp_id> -AmountInCents <total-paise>
   ```