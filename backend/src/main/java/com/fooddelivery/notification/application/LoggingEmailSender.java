package com.fooddelivery.notification.application;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.notifications.email.provider", havingValue = "log", matchIfMissing = true)
public class LoggingEmailSender implements EmailSender {

    @Override
    public void send(UUID notificationId, String type, String recipientEmail, String title, String body) {
        log.info("EMAIL notification dispatched id={} type={} to={}",
                notificationId, type, maskEmail(recipientEmail));
    }

    static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        String trimmed = email.trim();
        int at = trimmed.indexOf('@');
        if (at <= 0 || at == trimmed.length() - 1) {
            return "***";
        }
        String local = trimmed.substring(0, at);
        String domain = trimmed.substring(at + 1);
        int dot = domain.lastIndexOf('.');
        String maskedLocal = local.charAt(0) + "***";
        if (dot > 0 && dot < domain.length() - 1) {
            String host = domain.substring(0, dot);
            String tld = domain.substring(dot + 1);
            return maskedLocal + "@" + host.charAt(0) + "***." + tld;
        }
        return maskedLocal + "@" + domain.charAt(0) + "***";
    }
}
