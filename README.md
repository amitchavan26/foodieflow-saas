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
- **Geospatial restaurant discovery & storefront details** — PostGIS `ST_DWithin` nearby search (`GET /api/v1/restaurants?lat=&lng=&radiusMeters=`), public restaurant detail (`GET /api/v1/restaurants/{id}` with categories, hours, and available items), and available menu items (`GET /api/v1/restaurants/{id}/menu-items`), hiding `PENDING_APPROVAL`/`SUSPENDED`/paused/deleted restaurants (`404`).
- **Restaurant onboarding & owner management** — `POST /api/v1/restaurants/onboard` (`CUSTOMER`, one restaurant per owner via `uq_restaurants_owner_active`), `GET /api/v1/restaurants/onboard/status`, `RestaurantOnboardingService.approveRestaurant`, and `/api/v1/owner/restaurants/**` (profile/hours/coordinates update, pause/resume, category & menu item CRUD with `RestaurantAccessService` `404` tenancy checks).
- **Server-priced order creation & Razorpay checkout orders** — `POST /api/v1/restaurants/{id}/orders` (`CUSTOMER`-only) computes totals from catalog prices (capped by `app.orders.max-total-cents`, default `1000000` paise) and initializes a Razorpay order via env-configured API keys.
- **Verified Razorpay webhook & idempotency** — `POST /api/v1/webhooks/razorpay` validates `X-Razorpay-Signature` (HMAC-SHA256), deduplicates by event ID, verifies amount & `INR` currency, skips `CANCELLED` orders, and transitions `PENDING_PAYMENT` → `PAID`.
- **Order-read tenancy & SSE tracking** — `GET /api/v1/orders/my-orders`, `GET /api/v1/orders/{id}`, and `GET /api/v1/orders/{id}/track` enforce customer ownership (`404` for other users) and stream SSE status updates + heartbeats (with an opt-in, deduplicated dev workflow simulator).
- **Database schema migrations** — Flyway migrations `V1`–`V9` validated against PostgreSQL 15 + PostGIS 3.3 (`hibernate.ddl-auto=validate`).

### Planned
- Order acceptance/rejection (`confirm`), kitchen prep transitions, and `READY` marking
- Driver onboarding, assignment/dispatch, driver location pings, and delivery confirmation
- Admin endpoints (including restaurant/driver approval endpoints) and platform operations console
- Notification module (email / SMS / push) and transactional outbox

### Known limitations
- `RESTAURANT_OWNER` accounts cannot place orders (`POST /api/v1/restaurants/{id}/orders` is `CUSTOMER`-only).
- Opening hours (`restaurant_opening_hours`) are stored and exposed, and are not yet enforced when placing orders.
- Admin approval HTTP endpoints arrive in Phase 5 (`RestaurantOnboardingService.approveRestaurant` exists as a service method in Phase 2).
- The Razorpay webhook validates paid amount, currency (`INR`), and skips already-`CANCELLED` orders, but automatic refund initiation on cancelled/mismatched webhooks is deferred to Phase 3.
- The order workflow simulator is a dev-only demo flag (`app.workflow-simulator.enabled`) that fakes the order lifecycle without payment.
- The `dev` profile activates `DevDataSeeder` (seeding known test accounts) and must never be used in production; production runs use `SPRING_PROFILES_ACTIVE=prod` (configured in `backend/Dockerfile`) with env-only secrets.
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
Enforced by `ModularMonolithArchitectureTest` (ArchUnit): feature modules cannot access other modules' `.domain..` or `.infrastructure..` packages directly, and core `common` packages (`persistence`, `exception`, `async`, `DataSeeder`, `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `RateLimitFilter`) have no feature-module dependencies. Known pre-existing exceptions in `common`:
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
| GET | `/api/v1/restaurants?lat=&lng=&radiusMeters=` | Nearby restaurants |
| POST | `/api/v1/restaurants/{id}/orders` | Create order + payment session |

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

4. Start the backend and frontend:
   ```powershell
   Set-Location backend
   ./gradlew bootRun
   ```
   ```powershell
   Set-Location frontend
   npm run dev
   ```