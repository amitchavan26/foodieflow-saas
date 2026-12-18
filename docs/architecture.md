> Target design. See README 'Feature Status' for what is implemented.

# System Architecture — Food Delivery SaaS (Layer 2)

**Status:** Target architecture for Layer 2 (System Architecture)
**Depends on:** [system-design.md](./system-design.md)  
**Style:** Modular monolith — one Spring Boot 3 process, one PostgreSQL, optional Redis  
**Frontend:** Next.js (App Router), role-based route groups against one API

> This is a target design, not an inventory of shipped components. The current implementation has seven feature packages (including `admin`), uses `restaurant_id` as its tenant key, serves local API traffic on `8081` and production-container traffic on `8080`, and does not currently include Redis, Actuator health routes, or a persisted backend cart. Redis and the health routes below are proposals, not deployed behavior. See [README.md](../README.md) for implemented features and known limitations.

> Layer 2 defines **module boundaries, folder structure, communication, and risks**. Examples below that are not in the implementation are target-state guidance.

---

## 1. Architectural intent

Ship V1 as a **modular monolith**:

- **One artifact** (`food-delivery-api`) so we can hit 99.9% uptime and &lt;2s p95 without distributed-system tax.
- **Seven feature modules** in the current code: User, Restaurant, Order, Payment, Delivery, Notification, and Admin.
- **Package-by-feature**, not package-by-layer at the top level.
- **Dependencies point inward to `common` and sideways only through published APIs / events** — never into another module’s `infrastructure` or JPA entities.

Extract a module to a service only after a measured bottleneck (typically Delivery location fan-out or Payment webhooks).

---

## 2. Component diagram (modular monolith)

```mermaid
flowchart TB
  subgraph clients [Clients]
    NX["Next.js<br/>Customer / Restaurant / Driver / Admin"]
  end

  subgraph edge [Edge]
    LB["Load balancer / TLS"]
  end

  subgraph monolith ["Spring Boot 3 Modular Monolith — food-delivery-api"]
    API["API / Security / Tenancy filters<br/>com.fooddelivery.common"]

    U["User module"]
    R["Restaurant module"]
    O["Order module"]
    P["Payment module"]
    D["Delivery module"]
    N["Notification module"]
    A["Admin module"]

    BUS["Spring ApplicationEventPublisher<br/>in-process domain events"]
  end

  subgraph data [Data plane]
    PG[("PostgreSQL<br/>shared schema + restaurant_id")]
    RD[("Redis<br/>proposed; not currently used")]
  end

  subgraph ext [External adapters]
    PSP["Payment PSP"]
    MSG["Email / SMS / Push"]
    MAP["Maps / geocoding"]
  end

  NX --> LB --> API
  API --> U
  API --> R
  API --> O
  API --> P
  API --> D
  API --> N
  API --> A

  O -.->|"sync port: CatalogQuery, UserQuery"| R
  O -.->|"sync port: UserQuery"| U
  P -.->|"sync port: OrderQuery"| O
  D -.->|"sync port: OrderQuery"| O

  O --> BUS
  P --> BUS
  D --> BUS
  R --> BUS
  U --> BUS
  BUS --> N
  BUS --> D
  BUS --> P
  BUS --> O
  BUS --> R

  U --> PG
  R --> PG
  O --> PG
  P --> PG
  D --> PG
  N --> PG
  A --> PG

  R --> RD
  D --> RD
  API --> RD

  P --> PSP
  N --> MSG
  D --> MAP
  R --> MAP
```

**How to read the arrows**

- Solid `API → module`: HTTP adapters in that module handle the request.
- Dashed `sync port`: **read-only interface** owned by the *providing* module, implemented in that module, consumed by another. No JPA entity sharing.
- `module → BUS`: publish domain events. Subscribers must be **idempotent**.

---

## 3. Module responsibilities and ownership

| Module | Owns (write) | Must not |
| --- | --- | --- |
| **User** | Customer, restaurant-owner, driver, and admin identities; credentials; roles | Menu, orders, charges |
| **Restaurant** | Tenant, storefront, hours, menu, availability, pause | Payment capture, driver assignment |
| **Order** | Order aggregate, line snapshots, order state machine | PSP API calls; driver GPS |
| **Payment** | Payment intents, webhook inbox, refund records | Order line edits |
| **Delivery** | Assignment, delivery state, location pings, tracking sessions | Menu; charging customers |
| **Notification** | Templates, outbox of messages, provider send | Business decisions (no “cancel order” from here) |
| **Admin** | Platform operations, metrics, audit logs | Tenant-owned business writes except explicit admin operations |
| **common** | Auth filters, tenant context, error model, event base types, clock, IDs | Business workflows |

**Ownership rule:** if two modules need the same write, the row’s classification in Layer 1 decides. Orders are written only by Order (Delivery/Payment emit events; Order listens and mutates *order* state).

---

## 4. Target Java package-by-feature structure

Root package: `com.fooddelivery`.

The structure below is illustrative rather than an exact file listing. The current tree includes a separate `admin` package; the cart is held in the frontend and has no persisted backend cart API. Redis adapters and several example types below are future-state proposals. Other modules may depend only on `*.api` query/command ports and explicitly exported event types.

```text
backend/src/main/java/com/fooddelivery/
├── FoodDeliveryApplication.java
│
├── config/                              # wiring only (security, jackson, async, redis)
│   ├── SecurityConfig.java
│   ├── AsyncConfig.java
│   ├── RedisConfig.java
│   └── PersistenceConfig.java
│
├── common/
│   ├── api/                             # ProblemDetail, pagination, idempotency filter
│   ├── security/                        # Jwt, CurrentUser, method security
│   ├── tenancy/                         # TenantContext, TenantFilter, TenantEntity
│   ├── event/                           # DomainEvent base, EventMetadata
│   ├── exception/                       # DomainException → HTTP mapping
│   └── persistence/                     # BaseAuditedEntity, clock, UUID strategy
│
├── user/
│   ├── api/
│   │   ├── UserController.java          # customer profile, addresses
│   │   ├── AuthController.java
│   │   ├── dto/
│   │   └── query/                       # UserQueryPort (for other modules)
│   ├── application/
│   │   ├── AuthService.java
│   │   └── UserService.java
│   ├── domain/
│   │   ├── User.java
│   │   ├── Address.java
│   │   ├── Role.java
│   │   └── event/
│   └── infrastructure/
│       ├── UserRepository.java
│       └── jwt/
│
├── restaurant/
│   ├── api/
│   │   ├── RestaurantController.java    # public discovery + tenant admin
│   │   ├── MenuController.java
│   │   ├── dto/
│   │   └── query/                       # CatalogQueryPort (geo + menu snapshot)
│   ├── application/
│   │   ├── DiscoveryService.java
│   │   ├── MenuService.java
│   │   └── StorefrontService.java
│   ├── domain/
│   │   ├── Restaurant.java              # tenant aggregate
│   │   ├── MenuItem.java
│   │   ├── MenuCategory.java
│   │   ├── OpeningHours.java
│   │   └── event/
│   └── infrastructure/
│       ├── RestaurantRepository.java
│       ├── MenuRepository.java
│       └── cache/                       # Redis menu/discovery
│
├── order/
│   ├── api/
│   │   ├── OrderController.java
│   │   ├── dto/
│   │   └── query/                       # OrderQueryPort
│   ├── application/
│   │   ├── PlaceOrderService.java
│   │   └── OrderStateService.java       # listens to payment/delivery events
│   ├── domain/
│   │   ├── Order.java
│   │   ├── OrderLine.java
│   │   ├── OrderStatus.java
│   │   └── event/
│   │       ├── OrderPlacedEvent.java
│   │       ├── OrderAcceptedEvent.java
│   │       ├── OrderRejectedEvent.java
│   │       ├── OrderCancelledEvent.java
│   │       └── OrderReadyEvent.java
│   └── infrastructure/
│       ├── OrderRepository.java
│
├── payment/
│   ├── api/
│   │   ├── PaymentController.java       # start intent (authenticated)
│   │   ├── PaymentWebhookController.java
│   │   └── dto/
│   ├── application/
│   │   ├── PaymentService.java
│   │   └── WebhookInboxService.java
│   ├── domain/
│   │   ├── Payment.java
│   │   ├── PaymentStatus.java
│   │   └── event/
│   │       ├── PaymentAuthorizedEvent.java
│   │       ├── PaymentFailedEvent.java
│   │       ├── PaymentCapturedEvent.java
│   │       └── PaymentRefundedEvent.java
│   └── infrastructure/
│       ├── PaymentRepository.java
│       ├── WebhookInboxRepository.java
│       └── psp/                         # PSP adapter
│
├── delivery/
│   ├── api/
│   │   ├── DriverController.java
│   │   ├── DispatchAdminController.java
│   │   ├── TrackingController.java
│   │   └── dto/
│   ├── application/
│   │   ├── DispatchService.java
│   │   ├── TrackingService.java
│   │   └── DriverPresenceService.java
│   ├── domain/
│   │   ├── DeliveryJob.java
│   │   ├── DriverPresence.java
│   │   └── event/
│   │       ├── DriverAssignedEvent.java
│   │       ├── OrderPickedUpEvent.java
│   │       └── OrderDeliveredEvent.java
│   └── infrastructure/
│       ├── DeliveryRepository.java
│       ├── location/                    # Redis geo / pub-sub
│       └── maps/
│
├── notification/
    ├── api/                             # admin template hooks only; no public “send”
    ├── application/
    │   └── NotificationListeners.java   # @EventListener / @TransactionalEventListener
    ├── domain/
    │   ├── NotificationOutbox.java
    │   └── event/                       # none required outbound for V1
    └── infrastructure/
        ├── OutboxRepository.java
        └── gateway/                     # email/SMS/push adapters

└── admin/                               # platform operations and audit APIs

backend/src/main/resources/
├── application.yaml
├── application-prod.yaml
└── db/migration/                        # Flyway V1, V3–V13

backend/src/test/java/com/fooddelivery/
├── architecture/                        # ArchUnit: package dependency rules
├── tenancy/                             # cross-tenant isolation tests
└── <module>/                            # module tests mirror production packages
```

Frontend (target layout below; actual App Router routes in `frontend/src/app/` are flat paths `/`, `/login`, `/register`, `/restaurants/[id]`, `/orders/[id]/track`, `/profile/orders`, `/notifications`, `/owner`, `/owner/orders`, `/driver`, `/partner/restaurant`, `/partner/driver`, `/admin`, and `/api/orders/[id]/track`):

```text
frontend/
└── src/app/
    ├── (customer)/
    ├── (restaurant)/
    ├── (driver)/
    └── (admin)/
```

**Package dependency rules (enforced later with ArchUnit)**

1. `*.infrastructure` must not be imported outside its module.
2. `*.domain` of module A must not import `*.domain` of module B.
3. Cross-module **sync** calls go through `*.api.query` ports only.
4. Only `common` is imported freely (and it must not import feature modules).
5. `notification` must not import other modules’ `application` or `infrastructure`; it consumes events.

---

## 5. Inter-module communication strategy

### 5.1 Default: in-process domain events

Use **Spring `ApplicationEventPublisher`** + **`@TransactionalEventListener(phase = AFTER_COMMIT)`** for side effects that must not run if the originating transaction rolls back.

**Target canonical events (V1 target vs current code)**: current implementation publishes `OrderPlacedEvent` (`order.domain`) plus events in `common.event` (`OrderPaidEvent`, `OrderAcceptedEvent`, `OrderRejectedEvent`, `OrderPreparingEvent`, `OrderReadyEvent`, `OrderCancelledEvent`, `OrderPickedUpEvent`, `OrderDeliveredEvent`, `OrderDriverReleasedEvent`, `DriverAssignedEvent`, `DriverApprovedEvent`, `DriverSuspendedEvent`, `RestaurantApprovedEvent`, `RestaurantRejectedEvent`, `RestaurantSuspendedEvent`, `UserSuspendedEvent`, `RefundRequestedEvent`, `RefundProcessedEvent`, `RefundFailedEvent`). The `Payment*` event types in the target table below are not implemented separately (`PaymentStatus` is unused; `Order` uses `OrderStatus` + `paidAt`/`pspOrderId`/`pspPaymentId`).

| Event | Publisher | Subscribers |
| --- | --- | --- |
| `OrderPlacedEvent` | Order | Payment, Notification, Restaurant (ticket) |
| `PaymentAuthorizedEvent` | Payment | Order (`PENDING_PAYMENT` → `PAID`), Notification |
| `PaymentFailedEvent` | Payment | Order (fail/cancel), Notification |
| `OrderAcceptedEvent` | Order | Notification |
| `OrderRejectedEvent` / `OrderCancelledEvent` | Order | Payment (void/refund), Notification, Delivery (release) |
| `OrderReadyEvent` | Order | Delivery (dispatch), Notification |
| `DriverAssignedEvent` | Delivery | Order (status), Notification |
| `OrderPickedUpEvent` | Delivery | Order, Notification |
| `OrderDeliveredEvent` | Delivery | Order (complete), Payment (capture if auth-then-capture), Notification |
| `PaymentCapturedEvent` / `PaymentRefundedEvent` | Payment | Order, Notification |

**Event payload rules**

- Include: `eventId`, `occurredAt`, `restaurantId` where applicable, aggregate ids (`orderId`, …), **not** large graphs.
- Subscribers load what they need via their own repositories or query ports.
- Listeners are **idempotent** on `eventId` / aggregate version.
- Never wrap listener work in the publisher’s transaction (AFTER_COMMIT).

### 5.2 Sync query ports (allowed, narrow)

Use method calls on ports when the caller is in the **same request** and needs a consistent snapshot (in current code these interfaces live in `*.application`, e.g., `MenuCatalogQuery`, `UserAccountPort`, `OrderDeliveryPort`, `RestaurantOwnershipQuery`, `OrderPaymentService`, `RefundPort`):

- `PlaceOrderService` → `CatalogQueryPort.getSellableMenuSnapshot(tenantId, itemIds)`  
- `PlaceOrderService` → `UserQueryPort.getActiveAddress(customerId)`  
- `DispatchService` → `OrderQueryPort.getReadyOrder(orderId, tenantId)`

These ports return **immutable DTOs**, never JPA entities.

**Forbidden:** Order service injecting `MenuRepository`; circular module dependencies; HTTP-between-modules; Kafka/Rabbit as the V1 backbone.

### 5.3 Reliability upgrade path (same interfaces)

When AFTER_COMMIT listeners are not enough (process crash after commit, before notify):

1. **Transactional outbox table** in the publisher’s schema (`common` helper).
2. In-process poller publishes the same event types.
3. Only then consider a broker — **without changing event names or payloads**.

Payment **webhooks** already use an **inbox table** (at-least-once, deduped by PSP event id).

### 5.4 Frontend communication

- Next.js → REST/JSON on `/api/v1/...` (exact OpenAPI is a later layer).
- Tracking currently uses SSE plus polling and persisted latest driver coordinates. Redis-based location fan-out is a future option, not current behavior.
- No Next.js talking to PostgreSQL.

---

## 6. Runtime topology (V1)

```text
Browser (Next.js)
    → TLS load balancer
        → n × stateless Spring Boot instances
            → PostgreSQL primary (writes)
            → PostgreSQL replica (discovery/menu reads, when enabled)
            → optional Redis (future cache / tracking fan-out; not currently deployed)
        → PSP / SMS / Maps (egress)
```

Proposed health checks: `/health/live` and `/health/ready`. These routes are not currently implemented; the application does not include Spring Boot Actuator.

---

## 7. The three riskiest decisions — and mitigations

### Risk 1 — Modular monolith decays into a “big ball of mud”

**Why it is risky:** multiple feature modules in one JVM make illegal imports *easy*. Once Order reaches into Restaurant JPA mappings, tenant isolation and future extraction both become harder. Vibe-coded features tend to dump logic in `common` or a `util` service.

**Mitigation**

- Folder law in §4 is mandatory; `common` is not a business module.
- ArchUnit tests fail the build on forbidden dependencies (Layer 3+).
- Code review checklist: “which module owns this write?”
- Query ports + events only; no shared Hibernate entities across modules.
- If a change needs files in 3+ modules, stop and redesign the event/port.

### Risk 2 — Order / Payment consistency without 2PC

**Why it is risky:** checkout spans Order persist + PSP. Dual writes cause “paid but no order” or “order with no money”. This is the highest-money failure mode and directly hits trust and 99.9% *correct* availability.

**Mitigation**

- **Idempotency-Key** on place-order and on create-payment-intent is a target requirement; it is not currently implemented.
- State machine: order `PENDING_PAYMENT` until `PaymentAuthorizedEvent`.
- PSP webhook events are deduplicated in `webhook_event_logs`; a generalized persistent webhook inbox is not implemented.
- A transactional outbox is a future reliability improvement; the current notification listener is best-effort after commit.
- Refunds are Payment-owned; `Refund` records track `PENDING` / `PROCESSED` / `FAILED` (`OrderStatus` currently transitions cancelled orders to `CANCELLED`, with no separate `REFUNDED` order status).
- Target reconciliation job: `PENDING_PAYMENT` older than T minutes vs PSP (not currently implemented).

### Risk 3 — Real-time tracking and peak-dinner reads inside one process

**Why it is risky:** handwritten NFRs imply dinner peaks and live tracking. Driver pings and catalog stampedes can exhaust the request pool and blow the **p95 &lt; 2s** budget even if business logic is fine.

**Mitigation**

- The target is write-light location ingest; the current implementation persists the latest driver coordinate in PostgreSQL and does not use Redis GEO/pub-sub.
- Separate Tomcat/WebFlux thread budget later if needed; V1: timeout + reject location pings with 429 rather than block checkout.
- Redis caching is not currently implemented; add it only after measuring the need and defining invalidation.
- Horizontal scale **stateless** instances first; pin sticky sessions never.
- Circuit-break Maps/PSP/SMS; checkout must not call Maps synchronously more than once (precompute zone).
- Explicit **extract trigger:** if Delivery CPU or Redis pub/sub saturates instances while Order p95 is still healthy, extract Delivery+tracking first — event names stay the same.

---

## 8. Mapping NFRs to architecture

| NFR | Architectural response |
| --- | --- |
| p95 &lt; 2s | Target: cache catalog; thin checkout path; no sync notification I/O; DB indexes on `restaurant_id` + geo |
| 99.9% uptime | Stateless multiply; ready checks; degraded notify/dispatch; rolling deploys |
| High traffic | Target: optional Redis/replica reads; idempotent writes; scale instances before splitting services |
| Tenant isolation | Current owner services check restaurant ownership and scope repository lookups by `restaurant_id`; no global Hibernate tenant filter is configured |

---

## 9. Explicitly deferred (do not sneak into V1 architecture)

- Kafka / Rabbit / saga orchestrators as default.
- Per-module databases.
- CQRS with a separate read model service (a DB replica + Redis is enough).
- Kubernetes operators, service mesh.
- Elasticsearch (revisit if discovery quality fails, not for scale theatre).

---

## 10. Handoff & Evolution Rules

Layer 3+ artifacts (API contracts, Flyway schema, tests, CI, and Java/Next.js modules) are now implemented. For subsequent changes:

- Keep modular monolith boundaries intact (`ModularMonolithArchitectureTest`); do not import another feature module's `domain` or `infrastructure` directly.
- Do not add another module without updating both Layer 1 and this file (and `ModularMonolithArchitectureTest`).
