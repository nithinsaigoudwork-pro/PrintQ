package com.printq.controller;

import com.printq.dto.OrderDtos.*;
import com.printq.entity.OrderStatus;
import com.printq.security.ShopPrincipal;
import com.printq.service.OrderService;
import com.printq.service.SseHubService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/shop/orders")
public class ShopOrderController {

    private final OrderService orderService;
    private final SseHubService sseHub;

    public ShopOrderController(OrderService orderService, SseHubService sseHub) {
        this.orderService = orderService;
        this.sseHub = sseHub;
    }

    @GetMapping
    public Page<ShopOrderResponse> listOrders(
            @AuthenticationPrincipal ShopPrincipal principal,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clampedSize = Math.max(1, Math.min(50, size));
        return orderService.listShopOrders(principal.shopId(), status, PageRequest.of(Math.max(0, page), clampedSize));
    }

    @GetMapping("/summary")
    public DailySummaryResponse getSummary(@AuthenticationPrincipal ShopPrincipal principal) {
        return orderService.getDailySummary(principal.shopId());
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribeQueue(@AuthenticationPrincipal ShopPrincipal principal) {
        return sseHub.subscribeShop(principal.shopId());
    }

    @PatchMapping("/{orderId}/status")
    public ShopOrderResponse updateStatus(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateOrderStatus(principal.shopId(), orderId, request.status());
    }

    @PostMapping("/{orderId}/cancel")
    public ShopOrderResponse cancelOrder(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable UUID orderId,
            @Valid @RequestBody CancelOrderRequest request) {
        return orderService.cancelOrder(principal.shopId(), orderId, request.reason());
    }

    @PostMapping("/{orderId}/mark-paid")
    public ShopOrderResponse markPaid(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable UUID orderId) {
        return orderService.markCounterOrderPaid(principal.shopId(), orderId);
    }

    @GetMapping("/{orderId}/files/{fileId}/url")
    public Map<String, String> getPrintFileUrl(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable UUID orderId,
            @PathVariable UUID fileId) {
        String url = orderService.getPrintReadyFileUrl(principal.shopId(), orderId, fileId);
        return Map.of("url", url);
    }

    @GetMapping("/{orderId}/files/{fileId}/content")
    public ResponseEntity<byte[]> getPrintFileContent(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable UUID orderId,
            @PathVariable UUID fileId) {
        OrderService.PrintFileContent content = orderService.readPrintReadyFile(principal.shopId(), orderId, fileId);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(content.contentType());
        } catch (IllegalArgumentException ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        String safeName = content.filename().replace("\"", "");
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(safeName).build().toString())
                .body(content.bytes());
    }
}
