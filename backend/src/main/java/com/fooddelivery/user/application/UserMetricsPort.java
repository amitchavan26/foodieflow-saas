package com.fooddelivery.user.application;

import java.util.Map;

public interface UserMetricsPort {

    Map<String, Long> countUsersByRole();
}
