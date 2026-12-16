package com.printq.service;

import com.printq.dto.UploadDtos.*;
import com.printq.entity.Shop;
import com.printq.entity.ShopPricing;
import com.printq.exception.ApiException;
import com.printq.repository.ShopPricingRepository;
import com.printq.repository.ShopRepository;
import com.printq.storage.StorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class UploadService {

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png"
    );

    private final ShopRepository shopRepository;
    private final ShopPricingRepository pricingRepository;
    private final StorageService storageService;
    private final FileMagicValidator magicValidator;
    private final PrintComposerService composerService;
    private final PricingService pricingService;
    private final RateLimiterService rateLimiter;

    public UploadService(
            ShopRepository shopRepository,
            ShopPricingRepository pricingRepository,
            StorageService storageService,
            FileMagicValidator magicValidator,
            PrintComposerService composerService,
            PricingService pricingService,
            RateLimiterService rateLimiter) {
        this.shopRepository = shopRepository;
        this.pricingRepository = pricingRepository;
        this.storageService = storageService;
        this.magicValidator = magicValidator;
        this.composerService = composerService;
        this.pricingService = pricingService;
        this.rateLimiter = rateLimiter;
    }

    public InitUploadResponse initUpload(String slug, InitUploadRequest req, String clientIp) {
        rateLimiter.checkLimit("upload-init:" + clientIp, 30, 60);

        Shop shop = findOpenShop(slug);
        if (!ALLOWED_MIME_TYPES.contains(req.contentType())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_FILE_TYPE",
                    "Only PDF, JPG, and PNG files are allowed");
        }
        if (req.sizeBytes() <= 0 || req.sizeBytes() > FileMagicValidator.MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "Each file must be 25 MB or smaller");
        }

        String objectKey = "shops/" + shop.getId() + "/tmp/" + UUID.randomUUID();
        StorageService.PresignedUpload presigned =
                storageService.createPresignedUpload(objectKey, req.contentType(), req.sizeBytes());
        String fallbackUrl = "/api/public/shops/" + shop.getSlug()
                + "/uploads/direct?key=" + URLEncoder.encode(objectKey, StandardCharsets.UTF_8);
        return new InitUploadResponse(presigned.objectKey(), presigned.uploadUrl(), presigned.headers(), fallbackUrl);
    }

    public void directUpload(String slug, String objectKey, byte[] body, String clientIp) {
        rateLimiter.checkLimit("upload-direct:" + clientIp, 30, 60);
        Shop shop = findOpenShop(slug);
        String expectedPrefix = "shops/" + shop.getId() + "/tmp/";
        if (objectKey == null || !objectKey.startsWith(expectedPrefix)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_OBJECT_KEY",
                    "Upload key does not belong to this shop");
        }
        if (body == null || body.length == 0 || body.length > FileMagicValidator.MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "Uploaded file must be between 1 byte and 25 MB");
        }
        String detectedMime = magicValidator.detectAndValidateMime(body);
        storageService.putBytes(objectKey, body, detectedMime);
    }

    public ConfirmUploadResponse confirmUpload(String slug, ConfirmUploadRequest req) {
        Shop shop = findOpenShop(slug);
        String expectedPrefix = "shops/" + shop.getId() + "/tmp/";
        if (!req.objectKey().startsWith(expectedPrefix)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_OBJECT_KEY",
                    "Upload key does not belong to this shop");
        }

        long sizeBytes = storageService.getObjectSize(req.objectKey());
        if (sizeBytes <= 0 || sizeBytes > FileMagicValidator.MAX_FILE_BYTES) {
            storageService.deleteObject(req.objectKey());
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "Uploaded file exceeds 25 MB limit");
        }

        String detectedMime;
        try {
            byte[] header = storageService.readLeadingBytes(req.objectKey(), 16);
            detectedMime = magicValidator.detectAndValidateMime(header);
        } catch (ApiException ex) {
            storageService.deleteObject(req.objectKey());
            throw ex;
        }

        int totalPages = 1;
        if ("application/pdf".equals(detectedMime)) {
            try {
                byte[] pdfBytes = storageService.readAllBytes(req.objectKey());
                totalPages = composerService.extractPdfPageCount(pdfBytes);
            } catch (ApiException ex) {
                storageService.deleteObject(req.objectKey());
                throw ex;
            }
        }

        return new ConfirmUploadResponse(req.objectKey(), detectedMime, sizeBytes, totalPages);
    }

    public QuoteResponse calculateQuote(String slug, QuoteRequest req) {
        Shop shop = shopRepository.findBySlugIgnoreCase(slug.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Print shop not found"));
        ShopPricing pricing = pricingRepository.findById(shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PRICING_NOT_FOUND", "Shop pricing not found"));

        List<QuoteItemResponse> items = new ArrayList<>(req.items().size());
        int totalPaise = 0;
        for (QuoteItemRequest item : req.items()) {
            QuoteItemResponse line = pricingService.calculateLine(pricing, item);
            items.add(line);
            totalPaise = Math.addExact(totalPaise, line.lineTotalPaise());
        }
        return new QuoteResponse(items, totalPaise);
    }

    private Shop findOpenShop(String slug) {
        Shop shop = shopRepository.findBySlugIgnoreCase(slug.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Print shop not found"));
        if (!shop.isOpen()) {
            throw new ApiException(HttpStatus.CONFLICT, "SHOP_CLOSED", "This print shop is currently closed");
        }
        return shop;
    }
}
