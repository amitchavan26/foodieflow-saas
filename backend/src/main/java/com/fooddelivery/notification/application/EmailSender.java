package com.fooddelivery.notification.application;

import java.util.UUID;

public interface EmailSender {

    void send(UUID notificationId, String type, String recipientEmail, String title, String body);
}
