package com.fooddelivery.notification.application;

import java.util.UUID;

public interface SmsSender {

    void send(UUID notificationId, String type, String recipientPhone, String title, String body);
}
