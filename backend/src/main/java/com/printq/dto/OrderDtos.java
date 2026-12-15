package com.printq.dto;

import com.printq.dto.UploadDtos.*;
import com.printq.entity.OrderStatus;
import com.printq.entity.PaymentMethod;
import com.printq.entity.PaymentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class OrderDtos {

    private OrderDtos() {}

    public record CreateOrderFileRequest(
            @NotBlank @Size(max = 512) String objectKey,
            @Size(max = 512) String backObjectKey,
            @NotBlank @Size(max = 255) String originalFilename,
            @NotNull PrintMode mode,
            @Min(1) @Max(100) int copies,
            @NotNull ColorMode colorMode,
            @NotNull Sided sided,
            @NotNull PaperSize paperSize,
            @NotNull Orientation orientation,
            @Size(max = 120) String pageRange
    ) {}

    public record CreateOrderRequest(
            @Size(max = 100) String customerName,
            @NotNull PaymentMethod paymentMethod,
            @NotEmpty @Valid List<CreateOrderFileRequest> files
    ) {}

    public record OrderFileResponse(
            UUID id,
            String originalFilename,
            String mimeType,
            long sizeBytes,
            int totalPages,
            PrintMode mode,
            int copies,
            ColorMode colorMode,
            Sided sided,
            PaperSize paperSize,
            Orientation orientation,
            String pageRange,
            int billablePages,
            int lineTotalPaise,
            boolean fileAvailable
    ) {}

    public record PublicOrderResponse(
            UUID id,
            String shopName,
            String shopSlug,
            String tokenNumber,
            String guestToken,
            String customerName,
            OrderStatus status,
            String cancelReason,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            int totalPaise,
            boolean filesDeleted,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<OrderFileResponse> files
    ) {}

    public record ShopOrderResponse(
            UUID id,
            String tokenNumber,
            String customerName,
            OrderStatus status,
            String cancelReason,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            int totalPaise,
            boolean filesDeleted,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<OrderFileResponse> files
    ) {}

    public record UpdateOrderStatusRequest(
            @NotNull OrderStatus status
    ) {}

    public record CancelOrderRequest(
            @NotBlank @Size(min = 2, max = 500) String reason
    ) {}

    public record DailySummaryResponse(
            long totalOrdersToday,
            long activeQueueCount,
            long collectedCount,
            long cancelledCount,
            long paidOnlinePaise,
            long payAtCounterPaise,
            long totalRevenuePaise
    ) {}
}
