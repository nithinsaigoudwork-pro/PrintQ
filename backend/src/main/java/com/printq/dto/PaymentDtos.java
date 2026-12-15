package com.printq.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class PaymentDtos {

    private PaymentDtos() {}

    public record UpdateRazorpaySettingsRequest(
            @NotBlank
            @Pattern(regexp = "^rzp_test_[A-Za-z0-9]+$",
                    message = "Only Razorpay TEST MODE keys (rzp_test_...) are allowed")
            @Size(max = 120)
            String keyId,

            @NotBlank
            @Size(min = 8, max = 200)
            String keySecret,

            @NotBlank
            @Size(min = 8, max = 200)
            String webhookSecret
    ) {}

    public record RazorpaySettingsResponse(
            boolean configured,
            String keyId,
            boolean testModeOnly
    ) {}

    public record CreateRazorpayOrderResponse(
            String razorpayOrderId,
            int amountPaise,
            String currency,
            String keyId,
            String shopName,
            String tokenNumber
    ) {}

    public record VerifyRazorpayPaymentRequest(
            @NotBlank String razorpayOrderId,
            @NotBlank String razorpayPaymentId,
            @NotBlank String razorpaySignature
    ) {}

    public record MarkPaymentFailedRequest(
            String razorpayOrderId,
            @Size(max = 500) String reason
    ) {}
}
