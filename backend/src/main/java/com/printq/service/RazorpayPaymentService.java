package com.printq.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printq.dto.OrderDtos.PublicOrderResponse;
import com.printq.dto.PaymentDtos.*;
import com.printq.entity.*;
import com.printq.exception.ApiException;
import com.printq.repository.PaymentRepository;
import com.printq.repository.PrintOrderRepository;
import com.printq.repository.RazorpayWebhookEventRepository;
import com.printq.repository.ShopRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RazorpayPaymentService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final ShopRepository shopRepository;
    private final PrintOrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final RazorpayWebhookEventRepository webhookEventRepository;
    private final SecretEncryptionService encryptionService;
    private final RazorpaySignatureService signatureService;
    private final RazorpayApiClient razorpayApiClient;
    private final OrderService orderService;
    private final SseHubService sseHub;
    private final ObjectMapper objectMapper;

    public RazorpayPaymentService(
            ShopRepository shopRepository,
            PrintOrderRepository orderRepository,
            PaymentRepository paymentRepository,
            RazorpayWebhookEventRepository webhookEventRepository,
            SecretEncryptionService encryptionService,
            RazorpaySignatureService signatureService,
            RazorpayApiClient razorpayApiClient,
            OrderService orderService,
            SseHubService sseHub,
            ObjectMapper objectMapper) {
        this.shopRepository = shopRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.encryptionService = encryptionService;
        this.signatureService = signatureService;
        this.razorpayApiClient = razorpayApiClient;
        this.orderService = orderService;
        this.sseHub = sseHub;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public RazorpaySettingsResponse getShopRazorpaySettings(UUID shopId) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
        boolean configured = isConfigured(shop);
        return new RazorpaySettingsResponse(configured, configured ? shop.getRazorpayKeyId() : null, true);
    }

    @Transactional
    public RazorpaySettingsResponse updateShopRazorpaySettings(UUID shopId, UpdateRazorpaySettingsRequest req) {
        if (!req.keyId().startsWith("rzp_test_")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TEST_MODE_ONLY",
                    "Only Razorpay Test Mode keys (rzp_test_...) are permitted");
        }
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));

        shop.setRazorpayKeyId(req.keyId().trim());
        shop.setRazorpayKeySecretEnc(encryptionService.encrypt(req.keySecret().trim()));
        shop.setRazorpayWebhookSecretEnc(encryptionService.encrypt(req.webhookSecret().trim()));
        shopRepository.save(shop);
        return new RazorpaySettingsResponse(true, shop.getRazorpayKeyId(), true);
    }

    @Transactional
    public CreateRazorpayOrderResponse createRazorpayOrder(String guestToken) {
        PrintOrder order = orderRepository.findByGuestToken(guestToken)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_PAID", "Order is already paid");
        }
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.COLLECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_CLOSED", "Order is already " + order.getStatus());
        }

        Shop shop = shopRepository.findById(order.getShopId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
        if (!isConfigured(shop) || !shop.getRazorpayKeyId().startsWith("rzp_test_")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RAZORPAY_NOT_CONFIGURED",
                    "Online payments are not configured for this shop");
        }

        // Reuse existing CREATED payment if present for this order
        var existingCreated = paymentRepository.findTopByOrderIdAndStatusOrderByCreatedAtDesc(
                order.getId(), PaymentRecordStatus.CREATED);
        if (existingCreated.isPresent()) {
            Payment p = existingCreated.get();
            return new CreateRazorpayOrderResponse(
                    p.getRazorpayOrderId(), p.getAmountPaise(), p.getCurrency(),
                    shop.getRazorpayKeyId(), shop.getName(), order.getTokenNumber());
        }

        String keySecret = encryptionService.decrypt(shop.getRazorpayKeySecretEnc());
        RazorpayApiClient.CreatedOrder rpOrder = razorpayApiClient.createOrder(
                shop.getRazorpayKeyId(), keySecret, order.getTotalPaise(), order.getTokenNumber());

        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setShopId(shop.getId());
        payment.setRazorpayOrderId(rpOrder.id());
        payment.setAmountPaise(order.getTotalPaise());
        payment.setCurrency("INR");
        payment.setStatus(PaymentRecordStatus.CREATED);
        paymentRepository.save(payment);

        order.setPaymentMethod(PaymentMethod.RAZORPAY);
        order.setPaymentStatus(PaymentStatus.PENDING);
        orderRepository.save(order);

        return new CreateRazorpayOrderResponse(
                rpOrder.id(), order.getTotalPaise(), "INR",
                shop.getRazorpayKeyId(), shop.getName(), order.getTokenNumber());
    }

    @Transactional
    public PublicOrderResponse verifyCheckoutPayment(String guestToken, VerifyRazorpayPaymentRequest req) {
        PrintOrder order = orderRepository.findByGuestToken(guestToken)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        Shop shop = shopRepository.findById(order.getShopId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
        Payment payment = paymentRepository.findByRazorpayOrderId(req.razorpayOrderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment order not found"));

        if (!payment.getOrderId().equals(order.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ORDER_MISMATCH", "Payment does not belong to this order");
        }

        String keySecret = encryptionService.decrypt(shop.getRazorpayKeySecretEnc());
        boolean valid = signatureService.verifyPaymentSignature(
                req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature(), keySecret);
        if (!valid) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE",
                    "Razorpay payment signature verification failed");
        }

        markPaymentCaptured(payment, order, shop, req.razorpayPaymentId());
        return orderService.toPublicResponse(order, shop);
    }

    @Transactional
    public PublicOrderResponse markPaymentFailedOrCancelled(String guestToken, MarkPaymentFailedRequest req) {
        PrintOrder order = orderRepository.findByGuestToken(guestToken)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        Shop shop = shopRepository.findById(order.getShopId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            return orderService.toPublicResponse(order, shop);
        }

        if (req.razorpayOrderId() != null && !req.razorpayOrderId().isBlank()) {
            paymentRepository.findByRazorpayOrderId(req.razorpayOrderId()).ifPresent(p -> {
                if (p.getOrderId().equals(order.getId()) && p.getStatus() != PaymentRecordStatus.CAPTURED) {
                    p.setStatus(PaymentRecordStatus.FAILED);
                    p.setFailureReason(req.reason() != null ? req.reason() : "Payment cancelled or failed");
                    paymentRepository.save(p);
                }
            });
        }

        order.setPaymentStatus(PaymentStatus.FAILED);
        orderRepository.save(order);
        PublicOrderResponse resp = orderService.toPublicResponse(order, shop);
        sseHub.notifyCustomer(order.getGuestToken(), "order-updated", resp);
        return resp;
    }

    @Transactional
    public PublicOrderResponse switchToPayAtCounter(String guestToken) {
        PrintOrder order = orderRepository.findByGuestToken(guestToken)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        Shop shop = shopRepository.findById(order.getShopId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_PAID", "Order is already paid online");
        }
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.COLLECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_CLOSED", "Order is already " + order.getStatus());
        }

        order.setPaymentMethod(PaymentMethod.PAY_AT_COUNTER);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        boolean movedToQueue = false;
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            order.setStatus(OrderStatus.RECEIVED);
            movedToQueue = true;
        }
        orderRepository.save(order);

        PublicOrderResponse resp = orderService.toPublicResponse(order, shop);
        sseHub.notifyCustomer(order.getGuestToken(), "order-updated", resp);
        if (movedToQueue) {
            sseHub.notifyShop(shop.getId(), "new-order", orderService.toShopResponse(order));
        }
        return resp;
    }

    /**
     * Initiates a Razorpay refund when a paid online order is cancelled.
     */
    @Transactional
    public void refundPaidOrder(PrintOrder order) {
        if (order.getPaymentMethod() != PaymentMethod.RAZORPAY || order.getPaymentStatus() != PaymentStatus.PAID) {
            return;
        }
        Payment payment = paymentRepository.findTopByOrderIdAndStatusOrderByCreatedAtDesc(
                        order.getId(), PaymentRecordStatus.CAPTURED)
                .orElse(null);
        if (payment == null || payment.getRazorpayPaymentId() == null) {
            return;
        }
        Shop shop = shopRepository.findById(order.getShopId()).orElseThrow();
        String keySecret = encryptionService.decrypt(shop.getRazorpayKeySecretEnc());

        try {
            RazorpayApiClient.CreatedRefund refund = razorpayApiClient.createRefund(
                    shop.getRazorpayKeyId(), keySecret, payment.getRazorpayPaymentId(), payment.getAmountPaise());
            payment.setRazorpayRefundId(refund.id());
            if ("processed".equalsIgnoreCase(refund.status())) {
                payment.setStatus(PaymentRecordStatus.REFUNDED);
                order.setPaymentStatus(PaymentStatus.REFUNDED);
            } else {
                payment.setStatus(PaymentRecordStatus.REFUND_INITIATED);
                order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
            }
            order.setRefundedPaise(order.getTotalPaise());
            if (order.getRefundedAt() == null) {
                order.setRefundedAt(OffsetDateTime.now(IST));
            }
        } catch (ApiException ex) {
            payment.setStatus(PaymentRecordStatus.REFUND_FAILED);
            payment.setFailureReason(ex.getMessage());
            order.setPaymentStatus(PaymentStatus.REFUND_FAILED);
        }
        paymentRepository.save(payment);
        orderRepository.save(order);
    }

    /**
     * Idempotent signed webhook processor for Razorpay events.
     */
    @Transactional
    public void processWebhook(byte[] rawBody, String signatureHeader, String eventIdHeader) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "MISSING_SIGNATURE", "Missing X-Razorpay-Signature");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAYLOAD", "Invalid webhook JSON");
        }

        String eventType = root.path("event").asText("");
        String rpOrderId = extractOrderId(root);
        if (rpOrderId == null || rpOrderId.isBlank()) {
            return; // Ignore unrelated events without an order reference
        }

        Payment payment = paymentRepository.findByRazorpayOrderId(rpOrderId).orElse(null);
        if (payment == null) {
            return; // Not our order
        }

        Shop shop = shopRepository.findById(payment.getShopId()).orElse(null);
        if (shop == null || shop.getRazorpayWebhookSecretEnc() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "WEBHOOK_NOT_CONFIGURED", "Shop webhook secret missing");
        }

        String webhookSecret = encryptionService.decrypt(shop.getRazorpayWebhookSecretEnc());
        if (!signatureService.verifyWebhookSignature(rawBody, signatureHeader, webhookSecret)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature");
        }

        String eventId = (eventIdHeader != null && !eventIdHeader.isBlank())
                ? eventIdHeader.trim()
                : sha256Hex(rawBody);

        if (webhookEventRepository.existsById(eventId)) {
            return; // Strictly idempotent: already processed
        }
        webhookEventRepository.save(new RazorpayWebhookEvent(eventId, eventType, rpOrderId));

        PrintOrder order = orderRepository.findById(payment.getOrderId()).orElse(null);
        if (order == null) return;

        switch (eventType) {
            case "order.paid", "payment.captured" -> {
                String rpPaymentId = root.path("payload").path("payment").path("entity").path("id").asText(null);
                if (order.getStatus() == OrderStatus.CANCELLED) {
                    // Late payment on an already-cancelled order -> capture & auto-refund
                    payment.setRazorpayPaymentId(rpPaymentId);
                    payment.setStatus(PaymentRecordStatus.CAPTURED);
                    order.setPaymentStatus(PaymentStatus.PAID);
                    paymentRepository.save(payment);
                    orderRepository.save(order);
                    refundPaidOrder(order);
                } else {
                    markPaymentCaptured(payment, order, shop, rpPaymentId);
                }
            }
            case "payment.failed" -> {
                if (order.getPaymentStatus() != PaymentStatus.PAID) {
                    String reason = root.path("payload").path("payment").path("entity")
                            .path("error_description").asText("Payment failed");
                    payment.setStatus(PaymentRecordStatus.FAILED);
                    payment.setFailureReason(reason);
                    order.setPaymentStatus(PaymentStatus.FAILED);
                    paymentRepository.save(payment);
                    orderRepository.save(order);
                    sseHub.notifyCustomer(order.getGuestToken(), "order-updated",
                            orderService.toPublicResponse(order, shop));
                }
            }
            case "refund.created", "refund.processed", "refund.failed" -> {
                String refundId = root.path("payload").path("refund").path("entity").path("id").asText(null);
                if (refundId != null) payment.setRazorpayRefundId(refundId);
                if ("refund.processed".equals(eventType)) {
                    payment.setStatus(PaymentRecordStatus.REFUNDED);
                    order.setPaymentStatus(PaymentStatus.REFUNDED);
                    order.setRefundedPaise(order.getTotalPaise());
                    if (order.getRefundedAt() == null) {
                        order.setRefundedAt(OffsetDateTime.now(IST));
                    }
                } else if ("refund.failed".equals(eventType)) {
                    payment.setStatus(PaymentRecordStatus.REFUND_FAILED);
                    order.setPaymentStatus(PaymentStatus.REFUND_FAILED);
                    order.setRefundedPaise(0);
                    order.setRefundedAt(null);
                } else {
                    payment.setStatus(PaymentRecordStatus.REFUND_INITIATED);
                    order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
                    order.setRefundedPaise(order.getTotalPaise());
                    if (order.getRefundedAt() == null) {
                        order.setRefundedAt(OffsetDateTime.now(IST));
                    }
                }
                paymentRepository.save(payment);
                orderRepository.save(order);
                sseHub.notifyCustomer(order.getGuestToken(), "order-updated",
                        orderService.toPublicResponse(order, shop));
            }
            default -> {
                // Other events acknowledged idempotently
            }
        }
    }

    private void markPaymentCaptured(Payment payment, PrintOrder order, Shop shop, String rpPaymentId) {
        boolean alreadyPaid = order.getPaymentStatus() == PaymentStatus.PAID;
        if (rpPaymentId != null && !rpPaymentId.isBlank()) {
            payment.setRazorpayPaymentId(rpPaymentId);
        }
        payment.setStatus(PaymentRecordStatus.CAPTURED);
        payment.setFailureReason(null);
        paymentRepository.save(payment);

        boolean movedToQueue = false;
        order.setPaymentStatus(PaymentStatus.PAID);
        if (order.getPaidAt() == null) {
            order.setPaidAt(OffsetDateTime.now(IST));
        }
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            order.setStatus(OrderStatus.RECEIVED);
            movedToQueue = true;
        }
        orderRepository.save(order);

        PublicOrderResponse publicResp = orderService.toPublicResponse(order, shop);
        sseHub.notifyCustomer(order.getGuestToken(), "order-updated", publicResp);
        if (movedToQueue && !alreadyPaid) {
            sseHub.notifyShop(shop.getId(), "new-order", orderService.toShopResponse(order));
        }
    }

    private static String extractOrderId(JsonNode root) {
        String fromPayment = root.path("payload").path("payment").path("entity").path("order_id").asText(null);
        if (fromPayment != null && !fromPayment.isBlank()) return fromPayment;
        String fromOrder = root.path("payload").path("order").path("entity").path("id").asText(null);
        if (fromOrder != null && !fromOrder.isBlank()) return fromOrder;
        String fromRefund = root.path("payload").path("refund").path("entity").path("order_id").asText(null);
        return (fromRefund != null && !fromRefund.isBlank()) ? fromRefund : null;
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isConfigured(Shop shop) {
        return shop.getRazorpayKeyId() != null && !shop.getRazorpayKeyId().isBlank()
                && shop.getRazorpayKeySecretEnc() != null && !shop.getRazorpayKeySecretEnc().isBlank();
    }
}
