package com.printq.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public final class UploadDtos {

    private UploadDtos() {}

    public enum PrintMode {
        STANDARD,
        AADHAAR_ID_2UP,
        PASSPORT_GRID
    }

    public enum ColorMode {
        BW,
        COLOR
    }

    public enum Sided {
        SINGLE,
        DOUBLE
    }

    public enum PaperSize {
        A4,
        A3,
        LETTER
    }

    public enum Orientation {
        PORTRAIT,
        LANDSCAPE
    }

    public record InitUploadRequest(
            @NotBlank @Size(max = 255) String filename,
            @NotBlank @Size(max = 100) String contentType,
            @Min(1) @Max(26214400) long sizeBytes
    ) {}

    public record InitUploadResponse(
            String objectKey,
            String uploadUrl,
            Map<String, String> headers,
            String fallbackUploadUrl
    ) {}

    public record ConfirmUploadRequest(
            @NotBlank @Size(max = 512) String objectKey
    ) {}

    public record ConfirmUploadResponse(
            String objectKey,
            String mimeType,
            long sizeBytes,
            int totalPages
    ) {}

    public record QuoteItemRequest(
            @NotNull PrintMode mode,
            @Min(1) @Max(100) int copies,
            @NotNull ColorMode colorMode,
            @NotNull Sided sided,
            @NotNull PaperSize paperSize,
            @NotNull Orientation orientation,
            @Size(max = 120) String pageRange,
            @Min(1) @Max(2000) int totalPages
    ) {}

    public record QuoteRequest(
            @NotEmpty @Valid List<QuoteItemRequest> items
    ) {}

    public record QuoteItemResponse(
            int billablePages,
            int lineTotalPaise
    ) {}

    public record QuoteResponse(
            List<QuoteItemResponse> items,
            int totalPaise
    ) {}
}
