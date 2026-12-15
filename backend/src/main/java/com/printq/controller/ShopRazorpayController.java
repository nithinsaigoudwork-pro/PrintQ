package com.printq.controller;

import com.printq.dto.PaymentDtos.RazorpaySettingsResponse;
import com.printq.dto.PaymentDtos.UpdateRazorpaySettingsRequest;
import com.printq.security.ShopPrincipal;
import com.printq.service.RazorpayPaymentService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shop/razorpay")
public class ShopRazorpayController {

    private final RazorpayPaymentService paymentService;

    public ShopRazorpayController(RazorpayPaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping
    public RazorpaySettingsResponse getSettings(@AuthenticationPrincipal ShopPrincipal principal) {
        return paymentService.getShopRazorpaySettings(principal.shopId());
    }

    @PutMapping
    public RazorpaySettingsResponse updateSettings(
            @AuthenticationPrincipal ShopPrincipal principal,
            @Valid @RequestBody UpdateRazorpaySettingsRequest request) {
        return paymentService.updateShopRazorpaySettings(principal.shopId(), request);
    }
}
