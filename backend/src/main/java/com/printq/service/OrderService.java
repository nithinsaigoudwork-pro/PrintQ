package com.printq.service;

import com.printq.dto.OrderDtos.*;
import com.printq.dto.UploadDtos.*;
import com.printq.entity.*;
import com.printq.exception.ApiException;
import com.printq.repository.PrintOrderRepository;
import com.printq.repository.ShopPricingRepository;
import com.printq.repository.ShopRepository;
import com.printq.storage.StorageService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final List<OrderStatus> ACTIVE_STATUSES = List.of(
            OrderStatus.RECEIVED, OrderStatus.PRINTING, OrderStatus.READY
    );

    private final ShopRepository shopRepository;
    private final ShopPricingRepository pricingRepository;
    private final PrintOrderRepository orderRepository;
    private final StorageService storageService;
    private final FileMagicValidator magicValidator;
    private final PrintComposerService composerService;
    private final PricingService pricingService;
    private final FileCleanupService cleanupService;
    private final SseHubService sseHub;
    private final RateLimiterService rateLimiter;
    private final ObjectProvider<RazorpayPaymentService> razorpayPaymentServiceProvider;

    public OrderService(
            ShopRepository shopRepository,
            ShopPricingRepository pricingRepository,
            PrintOrderRepository orderRepository,
            StorageService storageService,
            FileMagicValidator magicValidator,
            PrintComposerService composerService,
            PricingService pricingService,
            FileCleanupService cleanupService,
            SseHubService sseHub,
            RateLimiterService rateLimiter,
            ObjectProvider<RazorpayPaymentService> razorpayPaymentServiceProvider) {
        this.shopRepository = shopRepository;
        this.pricingRepository = pricingRepository;
        this.orderRepository = orderRepository;
        this.storageService = storageService;
        this.magicValidator = magicValidator;
        this.composerService = composerService;
        this.pricingService = pricingService;
        this.cleanupService = cleanupService;
        this.sseHub = sseHub;
        this.rateLimiter = rateLimiter;
        this.razorpayPaymentServiceProvider = razorpayPaymentServiceProvider;
    }

    @Transactional
    public PublicOrderResponse createOrder(
            String slug, CreateOrderRequest req, String idempotencyKey, String clientIp) {
        rateLimiter.checkLimit("order-create:" + clientIp, 20, 60);

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required");
        }

        Shop shopRef = shopRepository.findBySlugIgnoreCase(slug.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Print shop not found"));

        var existing = orderRepository.findByShopIdAndIdempotencyKey(shopRef.getId(), idempotencyKey.trim());
        if (existing.isPresent()) {
            return toPublicResponse(existing.get(), shopRef);
        }

        Shop shop = shopRepository.findByIdForUpdate(shopRef.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Print shop not found"));
        if (!shop.isOpen()) {
            throw new ApiException(HttpStatus.CONFLICT, "SHOP_CLOSED", "This print shop is currently closed");
        }

        ShopPricing pricing = pricingRepository.findById(shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PRICING_NOT_FOUND", "Shop pricing not found"));

        LocalDate today = LocalDate.now();
        if (!today.equals(shop.getTokenSeqDate())) {
            shop.setTokenSeqDate(today);
            shop.setDailyTokenSeq(0);
        }
        int nextSeq = shop.getDailyTokenSeq() + 1;
        shop.setDailyTokenSeq(nextSeq);
        shopRepository.save(shop);

        PrintOrder order = new PrintOrder();
        order.setShopId(shop.getId());
        order.setTokenNumber(String.format("PQ-%04d", nextSeq));
        order.setGuestToken(generateGuestToken());
        order.setIdempotencyKey(idempotencyKey.trim());
        order.setCustomerName(req.customerName() != null ? req.customerName().trim() : null);
        order.setPaymentMethod(req.paymentMethod());

        if (req.paymentMethod() == PaymentMethod.PAY_AT_COUNTER) {
            order.setStatus(OrderStatus.RECEIVED);
            order.setPaymentStatus(PaymentStatus.UNPAID);
        } else {
            order.setStatus(OrderStatus.AWAITING_PAYMENT);
            order.setPaymentStatus(PaymentStatus.PENDING);
        }

        OffsetDateTime expiresAt = OffsetDateTime.now().plusHours(24);
        int totalPaise = 0;

        for (CreateOrderFileRequest fReq : req.files()) {
            String expectedPrefix = "shops/" + shop.getId() + "/tmp/";
            if (!fReq.objectKey().startsWith(expectedPrefix)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_OBJECT_KEY",
                        "File key does not belong to this shop");
            }

            long sizeBytes = storageService.getObjectSize(fReq.objectKey());
            if (sizeBytes <= 0 || sizeBytes > FileMagicValidator.MAX_FILE_BYTES) {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                        "Uploaded file exceeds 25 MB limit");
            }

            byte[] header = storageService.readLeadingBytes(fReq.objectKey(), 16);
            String mimeType = magicValidator.detectAndValidateMime(header);
            int totalPages = 1;
            if ("application/pdf".equals(mimeType)) {
                totalPages = composerService.extractPdfPageCount(storageService.readAllBytes(fReq.objectKey()));
            }

            QuoteItemResponse lineQuote = pricingService.calculateLine(pricing, new QuoteItemRequest(
                    fReq.mode(), fReq.copies(), fReq.colorMode(), fReq.sided(),
                    fReq.paperSize(), fReq.orientation(),
                    fReq.pageRange() != null ? fReq.pageRange() : "all",
                    totalPages
            ));

            OrderFile file = new OrderFile();
            file.setS3Key(fReq.objectKey());
            file.setOriginalFilename(fReq.originalFilename().trim());
            file.setMimeType(mimeType);
            file.setSizeBytes(sizeBytes);
            file.setTotalPages(totalPages);
            file.setMode(fReq.mode());
            file.setCopies(fReq.copies());
            file.setColorMode(fReq.colorMode());
            file.setSided(fReq.sided());
            file.setPaperSize(fReq.paperSize());
            file.setOrientation(fReq.orientation());
            file.setPageRange(fReq.pageRange() != null && !fReq.pageRange().isBlank() ? fReq.pageRange().trim() : "all");
            file.setBillablePages(lineQuote.billablePages());
            file.setLineTotalPaise(lineQuote.lineTotalPaise());
            file.setExpiresAt(expiresAt);

            if (fReq.mode() == PrintMode.AADHAAR_ID_2UP) {
                byte[] frontBytes = storageService.readAllBytes(fReq.objectKey());
                byte[] backBytes = frontBytes;
                String backMime = mimeType;
                if (fReq.backObjectKey() != null && !fReq.backObjectKey().isBlank()) {
                    if (!fReq.backObjectKey().startsWith(expectedPrefix)) {
                        throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_OBJECT_KEY",
                                "Back file key does not belong to this shop");
                    }
                    backMime = magicValidator.detectAndValidateMime(
                            storageService.readLeadingBytes(fReq.backObjectKey(), 16));
                    backBytes = storageService.readAllBytes(fReq.backObjectKey());
                    storageService.deleteObject(fReq.backObjectKey());
                }
                byte[] compositePdf = composerService.composeAadhaar2Up(frontBytes, mimeType, backBytes, backMime);
                String compKey = "shops/" + shop.getId() + "/composite/" + UUID.randomUUID() + ".pdf";
                storageService.putBytes(compKey, compositePdf, "application/pdf");
                file.setCompositeS3Key(compKey);
            } else if (fReq.mode() == PrintMode.PASSPORT_GRID) {
                byte[] photoBytes = storageService.readAllBytes(fReq.objectKey());
                byte[] compositePdf = composerService.composePassportGrid(photoBytes, mimeType);
                String compKey = "shops/" + shop.getId() + "/composite/" + UUID.randomUUID() + ".pdf";
                storageService.putBytes(compKey, compositePdf, "application/pdf");
                file.setCompositeS3Key(compKey);
            }

            totalPaise = Math.addExact(totalPaise, lineQuote.lineTotalPaise());
            order.addFile(file);
        }

        order.setTotalPaise(totalPaise);
        PrintOrder saved = orderRepository.save(order);

        if (saved.getStatus() == OrderStatus.RECEIVED) {
            sseHub.notifyShop(shop.getId(), "new-order", toShopResponse(saved));
        }

        return toPublicResponse(saved, shop);
    }

    @Transactional(readOnly = true)
    public PublicOrderResponse getPublicOrder(String guestToken) {
        PrintOrder order = orderRepository.findByGuestToken(guestToken)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        Shop shop = shopRepository.findById(order.getShopId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
        return toPublicResponse(order, shop);
    }

    @Transactional(readOnly = true)
    public Page<ShopOrderResponse> listShopOrders(UUID shopId, OrderStatus statusFilter, Pageable pageable) {
        Page<UUID> idPage = (statusFilter != null)
                ? orderRepository.findIdsByShopIdAndStatus(shopId, statusFilter, pageable)
                : orderRepository.findIdsByShopIdAndStatusIn(shopId, ACTIVE_STATUSES, pageable);

        if (idPage.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, idPage.getTotalElements());
        }

        Map<UUID, PrintOrder> ordersById = orderRepository.findByIdIn(idPage.getContent()).stream()
                .collect(Collectors.toMap(PrintOrder::getId, Function.identity()));

        List<ShopOrderResponse> ordered = idPage.getContent().stream()
                .map(ordersById::get)
                .filter(Objects::nonNull)
                .map(this::toShopResponse)
                .toList();

        return new PageImpl<>(ordered, pageable, idPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public DailySummaryResponse getDailySummary(UUID shopId) {
        LocalDate todayIst = LocalDate.now(IST);
        OffsetDateTime startOfDay = todayIst.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endOfDay = todayIst.plusDays(1).atStartOfDay(IST).toOffsetDateTime();
        List<PrintOrder> orders = orderRepository.findDailyOrders(shopId, startOfDay);

        long active = 0;
        long collected = 0;
        long cancelled = 0;

        for (PrintOrder o : orders) {
            if (ACTIVE_STATUSES.contains(o.getStatus())) active++;
            if (o.getStatus() == OrderStatus.COLLECTED) collected++;
            if (o.getStatus() == OrderStatus.CANCELLED) cancelled++;
        }

        long paidOnline = 0;
        long payAtCounter = 0;
        for (PrintOrder o : orderRepository.findPaidOrdersInRange(shopId, startOfDay, endOfDay)) {
            if (o.getPaymentMethod() == PaymentMethod.RAZORPAY) {
                paidOnline += o.getTotalPaise();
            } else if (o.getPaymentMethod() == PaymentMethod.PAY_AT_COUNTER) {
                payAtCounter += o.getTotalPaise();
            }
        }
        long refunded = 0;
        for (PrintOrder o : orderRepository.findRefundedOrdersInRange(shopId, startOfDay, endOfDay)) {
            refunded += o.getRefundedPaise();
        }

        return new DailySummaryResponse(
                orders.size(),
                active,
                collected,
                cancelled,
                paidOnline,
                payAtCounter,
                (paidOnline + payAtCounter) - refunded
        );
    }

    @Transactional
    public ShopOrderResponse updateOrderStatus(UUID shopId, UUID orderId, OrderStatus nextStatus) {
        PrintOrder order = orderRepository.findByIdAndShopId(orderId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        validateTransition(order.getStatus(), nextStatus);
        order.setStatus(nextStatus);
        if (nextStatus == OrderStatus.COLLECTED
                && order.getPaymentMethod() == PaymentMethod.PAY_AT_COUNTER
                && order.getPaymentStatus() == PaymentStatus.UNPAID) {
            order.setPaymentStatus(PaymentStatus.PAID);
            if (order.getPaidAt() == null) {
                order.setPaidAt(OffsetDateTime.now(IST));
            }
        }
        PrintOrder saved = orderRepository.save(order);

        if (nextStatus == OrderStatus.COLLECTED) {
            cleanupService.deleteOrderFiles(saved);
        }

        Shop shop = shopRepository.findById(shopId).orElseThrow();
        ShopOrderResponse shopDto = toShopResponse(saved);
        sseHub.notifyCustomer(saved.getGuestToken(), "order-updated", toPublicResponse(saved, shop));
        sseHub.notifyShop(shopId, "order-updated", shopDto);
        return shopDto;
    }

    @Transactional
    public ShopOrderResponse cancelOrder(UUID shopId, UUID orderId, String reason) {
        PrintOrder order = orderRepository.findByIdAndShopId(orderId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (order.getStatus() == OrderStatus.COLLECTED || order.getStatus() == OrderStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CANCEL",
                    "Order is already " + order.getStatus());
        }

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(reason.trim());
        PrintOrder saved = orderRepository.save(order);
        cleanupService.deleteOrderFiles(saved);

        RazorpayPaymentService rpService = razorpayPaymentServiceProvider.getIfAvailable();
        if (rpService != null && saved.getPaymentMethod() == PaymentMethod.RAZORPAY
                && saved.getPaymentStatus() == PaymentStatus.PAID) {
            rpService.refundPaidOrder(saved);
        } else if (saved.getPaymentMethod() == PaymentMethod.PAY_AT_COUNTER
                && saved.getPaymentStatus() == PaymentStatus.PAID) {
            saved.setPaymentStatus(PaymentStatus.REFUNDED);
            saved.setRefundedPaise(saved.getTotalPaise());
            if (saved.getRefundedAt() == null) {
                saved.setRefundedAt(OffsetDateTime.now(IST));
            }
            saved = orderRepository.save(saved);
        }

        Shop shop = shopRepository.findById(shopId).orElseThrow();
        ShopOrderResponse shopDto = toShopResponse(saved);
        sseHub.notifyCustomer(saved.getGuestToken(), "order-updated", toPublicResponse(saved, shop));
        sseHub.notifyShop(shopId, "order-updated", shopDto);
        return shopDto;
    }

    @Transactional
    public ShopOrderResponse markCounterOrderPaid(UUID shopId, UUID orderId) {
        PrintOrder order = orderRepository.findByIdAndShopId(orderId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_MARK_PAID", "Cancelled orders cannot be marked paid");
        }
        if (order.getPaymentMethod() != PaymentMethod.PAY_AT_COUNTER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_COUNTER_ORDER",
                    "Only Pay at Counter orders can be marked paid manually");
        }
        if (order.getPaymentStatus() != PaymentStatus.PAID) {
            order.setPaymentStatus(PaymentStatus.PAID);
            if (order.getPaidAt() == null) {
                order.setPaidAt(OffsetDateTime.now(IST));
            }
            order = orderRepository.save(order);
        }

        Shop shop = shopRepository.findById(shopId).orElseThrow();
        ShopOrderResponse shopDto = toShopResponse(order);
        sseHub.notifyCustomer(order.getGuestToken(), "order-updated", toPublicResponse(order, shop));
        sseHub.notifyShop(shopId, "order-updated", shopDto);
        return shopDto;
    }

    @Transactional(readOnly = true)
    public String getPrintReadyFileUrl(UUID shopId, UUID orderId, UUID fileId) {
        PrintOrder order = orderRepository.findByIdAndShopId(orderId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        OrderFile file = order.getFiles().stream()
                .filter(f -> f.getId().equals(fileId))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "File not found"));

        String targetKey = file.getCompositeS3Key() != null ? file.getCompositeS3Key() : file.getS3Key();
        if (targetKey == null) {
            throw new ApiException(HttpStatus.GONE, "FILE_DELETED",
                    "File has already been deleted after collection or expiry");
        }

        String downloadName = file.getCompositeS3Key() != null
                ? order.getTokenNumber() + "-" + file.getMode().name().toLowerCase() + ".pdf"
                : order.getTokenNumber() + "-" + file.getOriginalFilename();
        return storageService.createPresignedDownloadUrl(targetKey, downloadName);
    }

    public record PrintFileContent(byte[] bytes, String contentType, String filename) {}

    /**
     * Read-only fallback stream for browser printing when direct S3 fetch is blocked by bucket CORS.
     * Strictly scoped to the authenticated shop owner's order.
     */
    @Transactional(readOnly = true)
    public PrintFileContent readPrintReadyFile(UUID shopId, UUID orderId, UUID fileId) {
        PrintOrder order = orderRepository.findByIdAndShopId(orderId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        OrderFile file = order.getFiles().stream()
                .filter(f -> f.getId().equals(fileId))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "File not found"));

        String targetKey = file.getCompositeS3Key() != null ? file.getCompositeS3Key() : file.getS3Key();
        if (targetKey == null) {
            throw new ApiException(HttpStatus.GONE, "FILE_DELETED",
                    "File has already been deleted after collection or expiry");
        }

        boolean isComposite = file.getCompositeS3Key() != null;
        String contentType = isComposite ? "application/pdf" : file.getMimeType();
        String filename = isComposite
                ? order.getTokenNumber() + "-" + file.getMode().name().toLowerCase() + ".pdf"
                : order.getTokenNumber() + "-" + file.getOriginalFilename();

        byte[] bytes = storageService.readAllBytes(targetKey);
        return new PrintFileContent(bytes, contentType, filename);
    }

    private static void validateTransition(OrderStatus current, OrderStatus next) {
        if (current == OrderStatus.AWAITING_PAYMENT || current == OrderStatus.COLLECTED || current == OrderStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION",
                    "Cannot transition from " + current + " to " + next);
        }
        if (next == OrderStatus.AWAITING_PAYMENT || next == OrderStatus.CANCELLED || next == OrderStatus.RECEIVED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS_TRANSITION",
                    "Invalid target status: " + next);
        }
    }

    private static String generateGuestToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public PublicOrderResponse toPublicResponse(PrintOrder o, Shop shop) {
        return new PublicOrderResponse(
                o.getId(),
                shop.getName(),
                shop.getSlug(),
                o.getTokenNumber(),
                o.getGuestToken(),
                o.getCustomerName(),
                o.getStatus(),
                o.getCancelReason(),
                o.getPaymentMethod(),
                o.getPaymentStatus(),
                o.getTotalPaise(),
                o.getFilesDeletedAt() != null,
                o.getCreatedAt(),
                o.getUpdatedAt(),
                o.getFiles().stream().map(OrderService::toFileResponse).toList()
        );
    }

    public ShopOrderResponse toShopResponse(PrintOrder o) {
        return new ShopOrderResponse(
                o.getId(),
                o.getTokenNumber(),
                o.getCustomerName(),
                o.getStatus(),
                o.getCancelReason(),
                o.getPaymentMethod(),
                o.getPaymentStatus(),
                o.getTotalPaise(),
                o.getFilesDeletedAt() != null,
                o.getCreatedAt(),
                o.getUpdatedAt(),
                o.getFiles().stream().map(OrderService::toFileResponse).toList()
        );
    }

    private static OrderFileResponse toFileResponse(OrderFile f) {
        return new OrderFileResponse(
                f.getId(),
                f.getOriginalFilename(),
                f.getMimeType(),
                f.getSizeBytes(),
                f.getTotalPages(),
                f.getMode(),
                f.getCopies(),
                f.getColorMode(),
                f.getSided(),
                f.getPaperSize(),
                f.getOrientation(),
                f.getPageRange(),
                f.getBillablePages(),
                f.getLineTotalPaise(),
                f.getS3Key() != null || f.getCompositeS3Key() != null
        );
    }
}
