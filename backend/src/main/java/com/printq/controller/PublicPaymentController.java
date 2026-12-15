package com.printq.controller;

import com.printq.dto.OrderDtos.PublicOrderResponse;
import com.printq.dto.PaymentDtos.*;
import com.printq.service.RazorpayPaymentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/orders/{guestToken}")
public class PublicPaymentController {

    private final RazorpayPaymentService paymentService;

    public PublicPaymentController(RazorpayPaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/razorpay/create-order")
    public CreateRazorpayOrderResponse createRazorpayOrder(@PathVariable String guestToken) {
        return paymentService.createRazorpayOrder(guestToken);
    }

    @PostMapping("/razorpay/verify")
    public PublicOrderResponse verifyPayment(
            @PathVariable String guestToken,
            @Valid @RequestBody VerifyRazorpayPaymentRequest request) {
        return paymentService.verifyCheckoutPayment(guestToken, request);
    }

    @PostMapping("/razorpay/mark-failed")
    public PublicOrderResponse markFailed(
            @PathVariable String guestToken,
            @Valid @RequestBody MarkPaymentFailedRequest request) {
        return paymentService.markPaymentFailedOrCancelled(guestToken, request);
    }

    @PostMapping("/pay-at-counter")
    public PublicOrderResponse switchToPayAtCounter(@PathVariable String guestToken) {
        return paymentService.switchToPayAtCounter(guestToken);
    }
}
