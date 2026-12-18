> Target design. See README 'Feature Status' for what is implemented.

# System Design — Food Delivery SaaS (Layer 1)

**Status:** V1 product target, updated against the current implementation
**Stack (locked):** Spring Boot 3 backend, Next.js frontend  
**Architecture style (locked):** Modular monolith  
**Implementation note:** This is the product target, not a statement that the repository contains no code. The implemented API, roles, and limitations are summarized in [README.md](../README.md); current route-level rules are in the controllers and `SecurityConfig`.

> This document records product scope and constraints. The current schema uses `restaurant_id`, and implementation details should not be inferred from target requirements that are explicitly marked as future work.

---

## 1. Problem statement

Build a **multi-tenant Food Delivery SaaS** that lets a platform operator run an online marketplace where:

- **Customers** discover nearby restaurants, place orders, pay, and track delivery.
- **Restaurants** manage menus, accept/prepare orders, and fulfill them.
- **Drivers** pick up and deliver orders with live status.
- **Admins** operate the platform (onboarding, catalog quality, commissions, disputes).

V1 is a **single-city, web-first marketplace** with restaurant tenancy isolation, not a set of microservices and not a white-label “one restaurant per deployment” product.

**Success for V1:** a customer can complete browse → cart → pay → restaurant accept → driver assign → delivered, with restaurant data never leaking across tenants, under the NFRs below.

---

## 2. Actors

| Actor | Who they are | Primary job |
| --- | --- | --- |
| Customer | End consumer on the platform | Find food, order, pay, track |
| Restaurant owner | Tenant user | Menu, storefront, accept/reject, prep status |
| Driver | Platform delivery partner | Accept assignment, pickup, deliver |
| Admin | Platform operator | Onboard tenants, config, disputes, ops |

Supporting (system) actors: **Payment provider**, **SMS/email/push gateway**, **Maps / geocoding** (consumed via adapters; not in-process modules).

---

## 3. Core user flows

### 3.1 Customer

1. **Register / login** — email/password authentication; JWT bearer token, with an HttpOnly cookie available for safe GET/SSE requests.
2. **Set delivery location** — pin or saved address; all discovery is geo-scoped.
3. **Discover restaurants** — nearby open restaurants, cuisine/search, ETA and fee estimates.
4. **View menu** — categories, items, variants, availability, photos.
5. **Cart** — quantities, item notes, restaurant lock (one restaurant per cart in V1).
6. **Checkout** — address, tip (optional), promo (optional, V1: platform coupons only).
7. **Pay** — V1 has no COD. The API creates an order in `PENDING_PAYMENT`; verified payment moves it to `PAID` before the restaurant can accept it.
8. **Track** — implemented order states: `PENDING_PAYMENT → PAID → ACCEPTED → PREPARING → READY → OUT_FOR_DELIVERY → DELIVERED`, with `CANCELLED` exits. `PENDING_ACCEPTANCE` is a legacy, unused enum value.
9. **History & support** — past orders, simple cancel-before-accept, rate restaurant/driver after delivery.

### 3.2 Restaurant

1. **Onboard** — admin-approved restaurant-owner account. Separate restaurant staff accounts/roles are not implemented.
2. **Configure storefront** — hours, prep time, delivery radius (platform-enforced max), pause/resume.
3. **Manage menu** — categories, items, prices, stock flags, 86 an item.
4. **Receive orders** — new-order alert; accept or reject with reason within SLA.
5. **Fulfill** — mark preparing / ready for pickup.
6. **View today’s board** — live tickets and basic sales for *this tenant only*.

### 3.3 Driver

1. **Go online** in a service zone.
2. **Receive assignment** (platform dispatch — V1: nearest available driver, not auction).
3. **Navigate to restaurant** → confirm pickup; an accept/decline assignment workflow is not implemented.
4. **Navigate to customer** → driver marks the delivery complete. Customer drop-off OTP verification is not implemented.
5. **Share location** while online; the current driver coordinate is persisted.

### 3.4 Admin

1. **Approve restaurant tenants** and commission plan.
2. **City / zone config** — service polygon, fees, peak flags.
3. **Catalog quality** — disable restaurants, force-pause, take down items.
4. **Order ops** — search any order, force-cancel with refund path, reassign driver.
5. **User ops** — suspend customer/driver accounts.
6. **Read-only finance snapshot** — GMV, platform fee, payouts *queued* (payout execution may be manual in V1).

### 3.5 Happy-path sequence (platform)

```text
Customer checkout
  → Order created as PENDING_PAYMENT
  → Payment authorized and verified
  → Order moves to PAID
  → Restaurant notified
  → Restaurant accepts
  → Kitchen prepares → ready
  → Dispatcher assigns driver
  → Pickup → drop-off
  → Payment captured / settled flag
  → Notifications at each transition
```

---

## 4. Functional requirements (V1)

### 4.1 Identity & access

- Implemented roles: `CUSTOMER`, `RESTAURANT_OWNER`, `DRIVER`, `ADMIN`.
- Restaurant-owner operations are scoped to restaurants owned by the authenticated user; a `RESTAURANT_STAFF` role is not implemented.
- Admin may cross tenants; every admin action is auditable.

### 4.2 Catalog & discovery

- Geo search: restaurants within delivery radius that are currently open.
- Filter by cuisine / veg / rating (rating can be a stored aggregate, not a live compute).
- Menu reads are tenant-scoped; public catalog is a **controlled projection** of tenant data.

### 4.3 Cart & order

- One active cart per customer; one restaurant per cart.
- Server-side price snapshot at place-order time (menu price changes must not mutate placed orders).
- Idempotent place-order (`Idempotency-Key`) is a target requirement and is not currently implemented.
- Cancel: customer may cancel until restaurant accept; after that, admin/restaurant policy.

### 4.4 Payment

- Integrate one PSP (see assumptions).
- Target payment states: `PENDING → AUTHORIZED → CAPTURED | FAILED | REFUNDED`. (`PaymentStatus` exists as an unused enum in `order.domain`; current code tracks `OrderStatus` including `PENDING_PAYMENT` / `PAID` / `CANCELLED`, plus `RefundStatus` (`PENDING`, `PROCESSED`, `FAILED`) on `refunds`.)
- Webhooks are the source of truth for PSP state; app APIs never trust client “payment success”.
- Store PSP references only; **no raw card data**.

### 4.5 Delivery

- Assignment occurs only after the restaurant marks the order `READY`; there is no assign-while-preparing option.
- Driver location updates for the assigned order’s tracking channel only.
- Completion confirmation required to close the order.

### 4.6 Notifications

- In-app notifications are implemented. Email and SMS currently use logging-only adapters and do not deliver externally.
- At-least-once delivery is acceptable; templates are tenant-branded with platform footer.

---

## 5. Non-functional requirements

These NFRs are first-class (from the Food Delivery system-design notes). They drive Layer 2 choices: cache, async events, connection pooling, and later horizontal scale of the **same** monolith.

### 5.1 Latency

| Path | Target |
| --- | --- |
| Interactive API (browse, menu, cart, place order ack) | **p95 &lt; 2s** end-to-end including network to our origin |
| Authenticated “hot” reads (menu, restaurant list with cache warm) | **p95 &lt; 300ms** at the application |
| Place-order + payment redirect/confirm handshake | **p95 &lt; 2s** for *our* work; PSP time is excluded but must be async/webhook-driven |
| Driver location ingest | Accept and enqueue **&lt; 100ms** app-side; fan-out to trackers is async |

**Design implication:** no synchronous cross-module chatty loops; cache restaurant list/menu; payment and notifications off the request thread after persist.

### 5.2 Availability

- **99.9% monthly uptime** for customer browse + order + pay APIs (~43 minutes downtime/month budget).
- Degraded modes (must be designed, not improvised):
  - Search cache stale-OK if DB replica lag.
  - If dispatcher is unhealthy: restaurant can still accept; assignment retries.
  - If notification provider is down: order still proceeds; retry queue.
- Payment webhook processing must survive process restart (persistent inbox).

### 5.3 Scale (high traffic)

V1 **capacity envelope** (planning numbers, not a promise of day-one load):

| Metric | Planning target |
| --- | --- |
| Concurrent customers (peak dinner) | 10,000 |
| Orders per minute (peak) | 200 |
| Driver location pings | 20/s sustained, 100/s peak |
| Catalog read:write | ~100:1 |

**Target scale strategy (monolith, not microservices; Redis and read replicas are not in the current runtime):**

1. Stateless app instances behind a load balancer (JWT).
2. PostgreSQL primary + read replica for catalog/discovery.
3. Optional Redis for session/rate-limit, menu/restaurant cache, or geo radius if measured and added.
4. Vertical then horizontal scale of the **same** deployable.
5. Split a module out **only** when a measured bottleneck or team/compliance constraint appears.

### 5.4 Consistency

| Data | Model |
| --- | --- |
| Payments, order totals, stock flags at checkout | **Strong** (single DB transaction in Order + Payment records) |
| Menu, hours, restaurant pause | **Read-your-writes** for the tenant; customers may see cache ≤ 60s |
| Driver location | **Eventual** (last ping wins) |
| Notifications | **Eventual**, at-least-once |

### 5.5 Security & tenancy (NFR)

- TLS everywhere.
- Tenant isolation is a **security NFR**, not a feature (see §6).
- Secrets in env / secret manager, never in git.
- PSP webhooks authenticated (signature).
- Rate limits in `RateLimitFilter` apply to `/api/v1/auth/login`, `/api/v1/auth/register`, `/api/v1/auth/logout`, `/api/v1/restaurants/*/orders`, and `/api/v1/orders/*/verify-payment`. Driver location pings (`POST /api/v1/driver/location`) are not currently rate-limited, and OTP is not part of the current authentication flow.

### 5.6 Observability (needed to *prove* 99.9% and &lt;2s)

- Structured logs with `traceId`, `tenantId`, `orderId`.
- Golden signals: latency, traffic, errors, saturation.
- A dedicated `/health` endpoint is not implemented; add a health check before relying on it for uptime monitoring.

---

## 6. Explicit tenancy model

### 6.1 What a tenant is

A **tenant = one Restaurant (legal/storefront entity)** with a stable `restaurant_id` (UUID).
A restaurant group with multiple outlets is **multiple tenants** in V1 (no parent-org hierarchy).

The **platform** is not a tenant; Admin operates in a **platform context** (`restaurant_id = null`, `role = ADMIN`).

### 6.2 Isolation style (V1): shared database, shared schema, discriminator column

| Option | V1 choice |
| --- | --- |
| Database | **One PostgreSQL**, shared schema |
| Isolation | **Row-level**: restaurant-owned rows use `restaurant_id` |
| Enforcement | Explicit application ownership checks and restaurant-scoped repository queries; no global Hibernate tenant filter is configured |
| Future escape hatch | Schema-per-tenant or DB-per-tenant for enterprise white-label — **out of V1** |

**Why this model:** marketplace queries (nearby restaurants, platform GMV) are cross-tenant by nature; schema-per-tenant makes discovery and admin ops expensive. Isolation is still strict for **writes and tenant reads**.

### 6.3 Data classification

| Class | Examples | Isolation rule |
| --- | --- | --- |
| **Tenant-owned** | Menu, hours, restaurant order tickets | Scoped by `restaurant_id` and authenticated owner ID. Separate restaurant staff accounts/roles are not implemented. |
| **Marketplace-shared** | Customers, addresses, drivers, zones, platform configuration | No restaurant `restaurant_id`. Restaurants must not query other customers except those on their orders. |
| **Shared-but-sliced** | Orders, payments, deliveries | Orders carry `restaurant_id` and customer user ID. Owners are scoped by restaurant ownership; customers by customer user ID; drivers by assignment; Admin may access platform-wide records. |
| **Platform-owned** | Admin users, commissions config, audit log | Admin only. |

### 6.4 Enforcement layers (defense in depth)

1. **JWT / security context** — `userId` and `roles`; restaurant ownership is checked against the authenticated user.
2. **API authorization** — role restrictions are declared on controllers and centrally in `SecurityConfig`.
3. **Service/repository checks** — owner and customer operations include owner/customer IDs and `restaurant_id` in lookups. A global persistence filter is not present.
4. **Tests** — integration tests exist and the E2E script (`scripts/e2e.ps1`) includes cross-tenant checks that passed two live runs against fresh `fooddelivery_e2e`.
5. **Admin access** — explicit `ADMIN` role allows platform-wide operations; actions are audited where implemented.

**Hard rule:** tenant-owned records must be checked against the owning `restaurant_id` and authenticated owner; do not rely on an ID-only lookup.

### 6.5 What is *not* isolated

- Global customer identity (one customer account works across restaurants).
- Global driver fleet (drivers are platform resources in V1).
- Public discovery index (derived from tenant catalogs).

---

## 7. Out of scope for V1

Do **not** design, document as required, or implement these until a later layer explicitly pulls them in:

- Native iOS/Android apps (Next.js responsive web only).
- Microservices split, Kubernetes-per-module, or message broker as the *primary* inter-module bus.
- Multi-region active-active, multi-city launch, or per-country compliance packs.
- White-label / schema-per-tenant / custom domains per restaurant.
- Restaurant groups, franchisor hierarchy, multi-outlet manager in one login.
- Grocery, dark stores, scheduled orders, group orders, dine-in, pickup-only marketplace mode (pickup *flag* may exist; not a separate product).
- Driver auction / surge pricing / ML dispatch / batching multiple orders per rider.
- In-app chat, live video, call masking.
- Loyalty, wallets (beyond PSP), subscriptions, corporate accounts.
- Real-time kitchen display hardware / POS injection.
- Automated weekly payouts and tax invoicing packs (queue + export is enough).
- Multi-PSP routing, saved cards vault UI beyond what the PSP-hosted page provides.
- Advanced search (typo-tolerant Elasticsearch) — PostgreSQL + Redis is V1.
- Customer-to-customer social, reviews with photos/moderation queue (simple 1–5 rating only).

---

## 8. Constraints for later layers

- Production backend and Next.js frontend code exist; future changes follow the modular monolith boundaries documented in `docs/architecture.md`.
- One Spring Boot 3 deployable; Next.js talks to it over HTTPS JSON APIs.
- Inter-module communication in-process (see `docs/architecture.md`).
- New features land in an existing module or a *named* new module — never in a generic `util` / `services` dump.
- NFRs in §5 are acceptance criteria for architecture, not slogans.

---

## 9. Open items owned by the product owner

See the three domain assumptions listed in the architecture handoff (and the chat close-out). Until confirmed, the defaults in those assumptions stand.
