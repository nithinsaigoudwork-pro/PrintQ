package com.printq.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public final class ShopDtos {

    private ShopDtos() {}

    public record ShopPricingDto(
            @Min(0) @Max(100000) int bwSinglePaise,
            @Min(0) @Max(100000) int bwDoublePaise,
            @Min(0) @Max(100000) int colorSinglePaise,
            @Min(0) @Max(100000) int colorDoublePaise,
            @Min(10000) @Max(100000) int a3MultiplierBps,
            @Min(0) @Max(100000) int aadhaar2upPaise,
            @Min(0) @Max(100000) int passportGridPaise
    ) {}

    public record UpdateShopStatusRequest(
            @NotNull Boolean open
    ) {}

    public record ShopProfileResponse(
            UUID id,
            String name,
            String slug,
            String ownerEmail,
            boolean open,
            boolean razorpayConfigured,
            ShopPricingDto pricing
    ) {}

    public record PublicShopResponse(
            UUID id,
            String name,
            String slug,
            boolean open,
            boolean onlinePaymentEnabled,
            ShopPricingDto pricing
    ) {}
}
