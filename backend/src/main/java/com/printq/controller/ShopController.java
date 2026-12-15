package com.printq.controller;

import com.printq.dto.ShopDtos.ShopPricingDto;
import com.printq.dto.ShopDtos.ShopProfileResponse;
import com.printq.dto.ShopDtos.UpdateShopStatusRequest;
import com.printq.security.ShopPrincipal;
import com.printq.service.ShopService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shop")
public class ShopController {

    private final ShopService shopService;

    public ShopController(ShopService shopService) {
        this.shopService = shopService;
    }

    @GetMapping("/me")
    public ShopProfileResponse getMe(@AuthenticationPrincipal ShopPrincipal principal) {
        return shopService.getOwnShop(principal.shopId());
    }

    @PatchMapping("/status")
    public ShopProfileResponse updateStatus(
            @AuthenticationPrincipal ShopPrincipal principal,
            @Valid @RequestBody UpdateShopStatusRequest request) {
        return shopService.updateOpenStatus(principal.shopId(), request.open());
    }

    @PutMapping("/pricing")
    public ShopPricingDto updatePricing(
            @AuthenticationPrincipal ShopPrincipal principal,
            @Valid @RequestBody ShopPricingDto request) {
        return shopService.updatePricing(principal.shopId(), request);
    }
}
