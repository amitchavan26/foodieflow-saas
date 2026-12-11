package com.fooddelivery.delivery.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OnboardDriverRequest(
        @NotBlank(message = "Vehicle type is required")
        @Size(max = 50, message = "Vehicle type must be 50 characters or fewer")
        String vehicleType,

        @NotBlank(message = "License number is required")
        @Size(max = 100, message = "License number must be 100 characters or fewer")
        String licenseNumber
) {
}
