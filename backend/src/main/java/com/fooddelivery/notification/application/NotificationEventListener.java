package com.fooddelivery.notification.application;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fooddelivery.common.event.DriverApprovedEvent;
import com.fooddelivery.common.event.DriverAssignedEvent;
import com.fooddelivery.common.event.DriverSuspendedEvent;
import com.fooddelivery.common.event.OrderAcceptedEvent;
import com.fooddelivery.common.event.OrderCancelledEvent;
import com.fooddelivery.common.event.OrderDeliveredEvent;
import com.fooddelivery.common.event.OrderDriverReleasedEvent;
import com.fooddelivery.common.event.OrderPaidEvent;
import com.fooddelivery.common.event.OrderPickedUpEvent;
import com.fooddelivery.common.event.OrderPreparingEvent;
import com.fooddelivery.common.event.OrderReadyEvent;
import com.fooddelivery.common.event.OrderRejectedEvent;
import com.fooddelivery.common.event.RefundFailedEvent;
import com.fooddelivery.common.event.RefundProcessedEvent;
import com.fooddelivery.common.event.RestaurantApprovedEvent;
import com.fooddelivery.common.event.RestaurantRejectedEvent;
import com.fooddelivery.common.event.RestaurantSuspendedEvent;
import com.fooddelivery.common.event.UserSuspendedEvent;
import com.fooddelivery.restaurant.application.RestaurantOwnerQuery;
import com.fooddelivery.restaurant.application.RestaurantOwnerQuery.RestaurantOwnerInfo;
import com.fooddelivery.user.application.UserAccountPort;
import com.fooddelivery.user.application.UserAccountPort.UserNotificationContact;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationOutboxService outboxService;
    private final RestaurantOwnerQuery restaurantOwnerQuery;
    private final UserAccountPort userAccountPort;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPaid(OrderPaidEvent event) {
        isolate("OrderPaid", () -> {
            String shortId = shortId(event.orderId());
            String amount = formatRupees(event.totalAmountInCents());
            RestaurantOwnerInfo rest = restaurantOwnerQuery.findRestaurantOwner(event.restaurantId()).orElse(null);
            String restName = rest != null ? rest.restaurantName() : "Restaurant";
            String firstName = firstNameOf(event.customerUserId(), "Customer");

            safeEnqueue(
                    "ORDER_PAID:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_PAID",
                    "Order confirmed (#" + shortId + ")",
                    "Hi " + firstName + ", payment of Rs " + amount + " at " + restName + " is confirmed."
            );

            if (rest != null && rest.ownerUserId() != null) {
                safeEnqueue(
                        "OWNER_NEW_ORDER:" + event.orderId(),
                        rest.ownerUserId(),
                        "OWNER_NEW_ORDER",
                        "New paid order (#" + shortId + ")",
                        "Order #" + shortId + " for Rs " + amount + " received at " + restName + "."
                );
            }
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderAccepted(OrderAcceptedEvent event) {
        isolate("OrderAccepted", () -> {
            String shortId = shortId(event.orderId());
            String restName = restaurantNameOf(event.restaurantId());
            safeEnqueue(
                    "ORDER_ACCEPTED:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_ACCEPTED",
                    "Order accepted (#" + shortId + ")",
                    restName + " accepted your order #" + shortId + "."
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPreparing(OrderPreparingEvent event) {
        isolate("OrderPreparing", () -> {
            String shortId = shortId(event.orderId());
            String restName = restaurantNameOf(event.restaurantId());
            safeEnqueue(
                    "ORDER_PREPARING:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_PREPARING",
                    "Preparing order (#" + shortId + ")",
                    restName + " is preparing your order #" + shortId + "."
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderReady(OrderReadyEvent event) {
        isolate("OrderReady", () -> {
            String shortId = shortId(event.orderId());
            String restName = restaurantNameOf(event.restaurantId());
            safeEnqueue(
                    "ORDER_READY:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_READY",
                    "Order ready (#" + shortId + ")",
                    "Your order #" + shortId + " at " + restName + " is ready for pickup."
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderRejected(OrderRejectedEvent event) {
        isolate("OrderRejected", () -> {
            String shortId = shortId(event.orderId());
            String restName = restaurantNameOf(event.restaurantId());
            String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
            String body = reason.isBlank()
                    ? restName + " could not accept your order #" + shortId + "."
                    : restName + " could not accept your order #" + shortId + ". Reason: " + reason + ".";
            safeEnqueue(
                    "ORDER_REJECTED:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_REJECTED",
                    "Order rejected (#" + shortId + ")",
                    body
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderCancelled(OrderCancelledEvent event) {
        isolate("OrderCancelled", () -> {
            String shortId = shortId(event.orderId());
            RestaurantOwnerInfo rest = restaurantOwnerQuery.findRestaurantOwner(event.restaurantId()).orElse(null);
            String restName = rest != null ? rest.restaurantName() : "Restaurant";
            String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
            String custBody = event.cancelledByCustomer()
                    ? "Your order #" + shortId + " at " + restName + " has been cancelled."
                    : (reason.isBlank()
                            ? "Order #" + shortId + " at " + restName + " was cancelled."
                            : "Order #" + shortId + " at " + restName + " was cancelled. Reason: " + reason + ".");

            safeEnqueue(
                    "ORDER_CANCELLED:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_CANCELLED",
                    "Order cancelled (#" + shortId + ")",
                    custBody
            );

            if (event.cancelledByCustomer() && rest != null && rest.ownerUserId() != null) {
                safeEnqueue(
                        "OWNER_ORDER_CANCELLED:" + event.orderId(),
                        rest.ownerUserId(),
                        "OWNER_ORDER_CANCELLED",
                        "Customer cancelled (#" + shortId + ")",
                        "Order #" + shortId + " at " + restName + " was cancelled by the customer."
                );
            }

            if (event.previousDriverUserId() != null) {
                safeEnqueue(
                        "DRIVER_ORDER_CANCELLED:" + event.orderId(),
                        event.previousDriverUserId(),
                        "DRIVER_ORDER_CANCELLED",
                        "Assigned order cancelled (#" + shortId + ")",
                        "Delivery for order #" + shortId + " was cancelled."
                );
            }
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderDriverReleased(OrderDriverReleasedEvent event) {
        if (event.previousDriverUserId() == null) {
            return;
        }
        String shortId = shortId(event.orderId());
        long ts = event.occurredAt() != null ? event.occurredAt().toEpochMilli() : 0L;
        safeEnqueue(
                "DRIVER_RELEASED:" + event.orderId() + ":" + event.previousDriverUserId() + ":" + ts,
                event.previousDriverUserId(),
                "DRIVER_ORDER_RELEASED",
                "Delivery unassigned (#" + shortId + ")",
                "You were unassigned from order #" + shortId + "."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDriverAssigned(DriverAssignedEvent event) {
        isolate("DriverAssigned", () -> {
            String shortId = shortId(event.orderId());
            String driverLabel = (event.driverFirstName() != null && !event.driverFirstName().isBlank())
                    ? event.driverFirstName()
                    : "Your driver";
            RestaurantOwnerInfo rest = restaurantOwnerQuery.findRestaurantOwner(event.restaurantId()).orElse(null);
            String restName = rest != null ? rest.restaurantName() : "Restaurant";
            long ts = event.occurredAt() != null ? event.occurredAt().toEpochMilli() : 0L;
            String suffix = event.orderId() + ":" + event.driverUserId() + ":" + ts;

            safeEnqueue(
                    "DRIVER_ASSIGNED:" + suffix,
                    event.customerUserId(),
                    "DRIVER_ASSIGNED",
                    "Driver assigned (#" + shortId + ")",
                    driverLabel + " (" + event.vehicleType() + ") has been assigned to your order #" + shortId + "."
            );

            if (rest != null && rest.ownerUserId() != null) {
                safeEnqueue(
                        "OWNER_DRIVER_ASSIGNED:" + suffix,
                        rest.ownerUserId(),
                        "OWNER_DRIVER_ASSIGNED",
                        "Driver assigned (#" + shortId + ")",
                        driverLabel + " is on the way to pick up order #" + shortId + "."
                );
            }

            safeEnqueue(
                    "DRIVER_JOB_ASSIGNED:" + suffix,
                    event.driverUserId(),
                    "DRIVER_JOB_ASSIGNED",
                    "New delivery assigned (#" + shortId + ")",
                    "Pick up order #" + shortId + " from " + restName + "."
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPickedUp(OrderPickedUpEvent event) {
        isolate("OrderPickedUp", () -> {
            String shortId = shortId(event.orderId());
            RestaurantOwnerInfo rest = restaurantOwnerQuery.findRestaurantOwner(event.restaurantId()).orElse(null);

            safeEnqueue(
                    "ORDER_PICKED_UP:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_PICKED_UP",
                    "Order picked up (#" + shortId + ")",
                    "Your order #" + shortId + " is out for delivery."
            );

            if (rest != null && rest.ownerUserId() != null) {
                safeEnqueue(
                        "OWNER_ORDER_PICKED_UP:" + event.orderId(),
                        rest.ownerUserId(),
                        "OWNER_ORDER_PICKED_UP",
                        "Order picked up (#" + shortId + ")",
                        "Order #" + shortId + " has been picked up by the driver."
                );
            }
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderDelivered(OrderDeliveredEvent event) {
        isolate("OrderDelivered", () -> {
            String shortId = shortId(event.orderId());
            String firstName = firstNameOf(event.customerUserId(), "Customer");
            safeEnqueue(
                    "ORDER_DELIVERED:" + event.orderId(),
                    event.customerUserId(),
                    "ORDER_DELIVERED",
                    "Order delivered (#" + shortId + ")",
                    "Hi " + firstName + ", your order #" + shortId + " was delivered. Enjoy your meal!"
            );
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundProcessed(RefundProcessedEvent event) {
        String shortId = shortId(event.orderId());
        String amount = formatRupees(event.amountInCents());
        safeEnqueue(
                "REFUND_PROCESSED:" + event.orderId(),
                event.customerUserId(),
                "REFUND_PROCESSED",
                "Refund processed (#" + shortId + ")",
                "Your refund of Rs " + amount + " for order #" + shortId + " has been processed."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundFailed(RefundFailedEvent event) {
        String shortId = shortId(event.orderId());
        String amount = formatRupees(event.amountInCents());
        safeEnqueue(
                "REFUND_FAILED:" + event.orderId(),
                event.customerUserId(),
                "REFUND_FAILED",
                "Refund delayed (#" + shortId + ")",
                "We could not complete your refund of Rs " + amount + " for order #" + shortId + "; we will retry."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRestaurantApproved(RestaurantApprovedEvent event) {
        safeEnqueue(
                "RESTAURANT_APPROVED:" + event.restaurantId(),
                event.ownerUserId(),
                "RESTAURANT_APPROVED",
                "Restaurant approved",
                event.restaurantName() + " has been approved! Open Owner Dashboard to manage your menu."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRestaurantRejected(RestaurantRejectedEvent event) {
        String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
        String body = reason.isBlank()
                ? event.restaurantName() + " was not approved."
                : event.restaurantName() + " was not approved. Reason: " + reason + ".";
        safeEnqueue(
                "RESTAURANT_REJECTED:" + event.restaurantId(),
                event.ownerUserId(),
                "RESTAURANT_REJECTED",
                "Restaurant application rejected",
                body
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRestaurantSuspended(RestaurantSuspendedEvent event) {
        long ts = event.occurredAt() != null ? event.occurredAt().toEpochMilli() : 0L;
        String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
        String body = reason.isBlank()
                ? event.restaurantName() + " has been suspended."
                : event.restaurantName() + " has been suspended. Reason: " + reason + ".";
        safeEnqueue(
                "RESTAURANT_SUSPENDED:" + event.restaurantId() + ":" + ts,
                event.ownerUserId(),
                "RESTAURANT_SUSPENDED",
                "Restaurant suspended",
                body
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDriverApproved(DriverApprovedEvent event) {
        safeEnqueue(
                "DRIVER_APPROVED:" + event.driverProfileId(),
                event.driverUserId(),
                "DRIVER_APPROVED",
                "Driver application approved",
                "Your driver application is approved. Open Driver Dashboard to go online."
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDriverSuspended(DriverSuspendedEvent event) {
        long ts = event.occurredAt() != null ? event.occurredAt().toEpochMilli() : 0L;
        String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
        String body = reason.isBlank()
                ? "Your driver account has been suspended."
                : "Your driver account has been suspended. Reason: " + reason + ".";
        safeEnqueue(
                "DRIVER_SUSPENDED:" + event.driverProfileId() + ":" + ts,
                event.driverUserId(),
                "DRIVER_SUSPENDED",
                "Driver account suspended",
                body
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserSuspended(UserSuspendedEvent event) {
        long ts = event.occurredAt() != null ? event.occurredAt().toEpochMilli() : 0L;
        String reason = NotificationOutboxService.sanitizePlainText(event.reason(), 300);
        String body = reason.isBlank()
                ? "Your account has been suspended."
                : "Your account has been suspended. Reason: " + reason + ".";
        safeEnqueue(
                "USER_SUSPENDED:" + event.userId() + ":" + ts,
                event.userId(),
                "USER_SUSPENDED",
                "Account suspended",
                body
        );
    }

    private void isolate(String handlerName, Runnable block) {
        try {
            block.run();
        } catch (Exception ex) {
            log.warn("Notification listener {} failed after commit: {}", handlerName, ex.getClass().getSimpleName());
        }
    }

    private void safeEnqueue(String eventId, UUID recipientUserId, String type, String title, String body) {
        try {
            outboxService.enqueue(eventId, recipientUserId, type, title, body);
        } catch (Exception ex) {
            log.warn("Notification enqueue failed for type={} eventId={}: {}", type, eventId, ex.getClass().getSimpleName());
        }
    }

    private String restaurantNameOf(UUID restaurantId) {
        return restaurantOwnerQuery.findRestaurantOwner(restaurantId)
                .map(RestaurantOwnerInfo::restaurantName)
                .orElse("Restaurant");
    }

    private String firstNameOf(UUID userId, String fallback) {
        return userAccountPort.findNotificationContact(userId)
                .map(UserNotificationContact::firstName)
                .filter(n -> n != null && !n.isBlank())
                .orElse(fallback);
    }

    private static String shortId(UUID id) {
        return id == null ? "unknown" : id.toString().substring(0, 8);
    }

    private static String formatRupees(long amountInCents) {
        long abs = Math.abs(amountInCents);
        return (amountInCents < 0 ? "-" : "") + (abs / 100) + "." + String.format("%02d", abs % 100);
    }
}
