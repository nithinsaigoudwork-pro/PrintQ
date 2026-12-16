package com.printq.controller;

import com.printq.dto.UploadDtos.*;
import com.printq.service.UploadService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/shops/{slug}")
public class PublicUploadController {

    private final UploadService uploadService;

    public PublicUploadController(UploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping("/uploads/init")
    public InitUploadResponse initUpload(
            @PathVariable String slug,
            @Valid @RequestBody InitUploadRequest request,
            HttpServletRequest httpRequest) {
        String clientIp = extractClientIp(httpRequest);
        return uploadService.initUpload(slug, request, clientIp);
    }

    @PutMapping("/uploads/direct")
    public void directUpload(
            @PathVariable String slug,
            @RequestParam String key,
            @RequestBody byte[] body,
            HttpServletRequest httpRequest) {
        uploadService.directUpload(slug, key, body, extractClientIp(httpRequest));
    }

    @PostMapping("/uploads/confirm")
    public ConfirmUploadResponse confirmUpload(
            @PathVariable String slug,
            @Valid @RequestBody ConfirmUploadRequest request) {
        return uploadService.confirmUpload(slug, request);
    }

    @PostMapping("/quote")
    public QuoteResponse quote(
            @PathVariable String slug,
            @Valid @RequestBody QuoteRequest request) {
        return uploadService.calculateQuote(slug, request);
    }

    private static String extractClientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
