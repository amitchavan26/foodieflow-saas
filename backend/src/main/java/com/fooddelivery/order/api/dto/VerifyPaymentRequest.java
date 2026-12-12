package com.fooddelivery.order.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerifyPaymentRequest(
        @NotBlank(message = "razorpayPaymentId is required")
        @Size(max = 128, message = "razorpayPaymentId is too long")
        String razorpayPaymentId,

        @NotBlank(message = "razorpaySignature is required")
        @Size(max = 256, message = "razorpaySignature is too long")
        String razorpaySignature
) {
}
