package com.printq.controller;

import com.printq.dto.OrderDtos.CreateOrderRequest;
import com.printq.dto.OrderDtos.PublicOrderResponse;
import com.printq.service.OrderService;
import com.printq.service.SseHubService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/public")
public class PublicOrderController {

    private final OrderService orderService;
    private final SseHubService sseHub;

    public PublicOrderController(OrderService orderService, SseHubService sseHub) {
        this.orderService = orderService;
        this.sseHub = sseHub;
    }

    @PostMapping("/shops/{slug}/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicOrderResponse createOrder(
            @PathVariable String slug,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request,
            HttpServletRequest httpRequest) {
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        String ip = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : httpRequest.getRemoteAddr();
        return orderService.createOrder(slug, request, idempotencyKey, ip);
    }

    @GetMapping("/orders/{guestToken}")
    public PublicOrderResponse getOrder(@PathVariable String guestToken) {
        return orderService.getPublicOrder(guestToken);
    }

    @GetMapping(value = "/orders/{guestToken}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribeOrder(@PathVariable String guestToken) {
        // Verify order exists before opening stream
        orderService.getPublicOrder(guestToken);
        return sseHub.subscribeCustomer(guestToken);
    }
}
