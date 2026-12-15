package com.printq.dto;

import com.printq.entity.OrderStatus;
import com.printq.entity.PaymentMethod;
import com.printq.entity.PaymentStatus;

import java.util.List;
import java.util.UUID;

public final class SalesDtos {

    private SalesDtos() {}

    public record PeriodCardDto(
            String label,
            long netRevenuePaise,
            long grossPaidPaise,
            long refundedPaise,
            long onlinePaise,
            long counterPaise,
            long orderCount,
            long previousRevenuePaise,
            long previousOrderCount,
            Double deltaPercent,
            int comparedDays
    ) {}

    public record DailyRevenuePoint(
            String date,
            String label,
            long netPaise,
            long onlinePaise,
            long counterPaise,
            long refundedPaise,
            long orderCount
    ) {}

    public record SalesOrderRow(
            UUID id,
            String dateIst,
            String createdAtIso,
            String tokenNumber,
            String customerName,
            int amountPaise,
            int refundedPaise,
            int netPaise,
            PaymentMethod paymentMethod,
            OrderStatus status,
            PaymentStatus paymentStatus
    ) {}

    public record SalesOverviewResponse(
            String mode,
            String selectedPeriod,
            String periodLabel,
            String startDate,
            String endDate,
            PeriodCardDto today,
            PeriodCardDto thisWeek,
            PeriodCardDto thisMonth,
            PeriodCardDto selectedSummary,
            List<DailyRevenuePoint> dailySeries,
            List<SalesOrderRow> orders
    ) {}
}
