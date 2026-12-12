package com.fooddelivery.notification.application;

import java.util.HashSet;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "app.notifications")
@Getter
@Setter
public class NotificationProperties {

    private int maxAttempts = 5;
    private long baseBackoffSeconds = 30;
    private int batchSize = 50;
    private int retentionDays = 30;
    private int maxInAppAgeDays = 90;

    private ChannelConfig email = new ChannelConfig(
            "log",
            new HashSet<>(Set.of(
                    "ORDER_PAID",
                    "ORDER_DELIVERED",
                    "ORDER_REJECTED",
                    "RESTAURANT_REJECTED",
                    "ORDER_CANCELLED",
                    "REFUND_PROCESSED",
                    "REFUND_FAILED"
            ))
    );

    private ChannelConfig sms = new ChannelConfig("log", new HashSet<>());

    @Getter
    @Setter
    public static class ChannelConfig {
        private String provider;
        private Set<String> enabledTypes;

        public ChannelConfig() {
            this.provider = "log";
            this.enabledTypes = new HashSet<>();
        }

        public ChannelConfig(String provider, Set<String> enabledTypes) {
            this.provider = provider;
            this.enabledTypes = enabledTypes;
        }
    }

    public boolean isEmailEnabledFor(String type) {
        return email.getEnabledTypes() != null && email.getEnabledTypes().contains(type);
    }

    public boolean isSmsEnabledFor(String type) {
        return sms.getEnabledTypes() != null && sms.getEnabledTypes().contains(type);
    }
}
