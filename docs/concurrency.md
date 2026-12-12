# Concurrency & Lock Ordering

Every multi-table database mutation follows an explicit locking order so concurrent workflows cannot deadlock.

## Lock Order by Operation

1. **Dispatch (`DispatchService.dispatchOrder`)**
   - `delivery_partners` (`status = 'ONLINE'` selected via `FOR UPDATE SKIP LOCKED`) → `orders` (`READY` and `delivery_partner_id IS NULL`) → `delivery_partners` (`BUSY`, same locked row) → `deliveries` (insert).
   - **Dispatch invariant**: `DispatchService` only locks `delivery_partners` rows with `status = 'ONLINE'` and skips any already-locked row (`SKIP LOCKED`). Admin and driver mutations (`adminReleaseDriver`, `adminForceCancel`, `deliverOrder`) only modify `delivery_partners` rows with `status = 'BUSY'` **after** updating `orders` and `deliveries`, so the `delivery_partners` predicates (`ONLINE` vs `BUSY`) are disjoint and no AB-BA lock cycle can form.

2. **Driver Pickup (`DriverService.pickupOrder`)**
   - `orders` (`READY` → `OUT_FOR_DELIVERY`) → `deliveries` (`ASSIGNED` → `PICKED_UP`).

3. **Driver Deliver (`DriverService.deliverOrder`)**
   - `orders` (`OUT_FOR_DELIVERY` → `DELIVERED`) → `deliveries` (`PICKED_UP` → `DELIVERED`) → `delivery_partners` (`BUSY` → `ONLINE`).

4. **Admin Release Driver (`OrderService.adminReleaseDriver` → `DeliveryAdminPortService.releaseAssignedDriver`)**
   - `orders` (`delivery_partner_id = NULL` where `READY` & assigned) → `deliveries` (delete `ASSIGNED`) → `delivery_partners` (`BUSY` → `ONLINE`) → `admin_audit_logs`.

5. **Admin Force-Cancel (`OrderService.adminForceCancel` → `DeliveryAdminPortService.cancelActiveDeliveryAndReleaseDriver`)**
   - `orders` (`CANCELLED`) → `refunds` (insert if paid) → `deliveries` (`CANCELLED`) → `delivery_partners` (`BUSY` → `ONLINE`) → `admin_audit_logs`.

6. **Driver Availability Offline/Online (`DriverService.updateAvailability`)**
   - `delivery_partners` only (commits transaction before calling `DispatchService.retryUnassignedReadyOrders`).

7. **Refund Processing (`RefundEventListener` → `RefundService.processRefund`)**
   - Runs `@TransactionalEventListener(AFTER_COMMIT)` in `PROPAGATION_REQUIRES_NEW`; reads `orders.psp_payment_id` and updates `refunds` only.

8. **Notification Outbox (`NotificationEventListener` / `NotificationOutboxProcessor`)**
   - Enqueue runs `@TransactionalEventListener(AFTER_COMMIT)` in `PROPAGATION_REQUIRES_NEW` (`notification_outbox` `ON CONFLICT DO NOTHING`); external dispatch claims due rows with `FOR UPDATE SKIP LOCKED` on `notification_outbox` only.
