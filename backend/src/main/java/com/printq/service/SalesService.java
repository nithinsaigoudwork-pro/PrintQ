package com.printq.service;

import com.printq.dto.SalesDtos.*;
import com.printq.entity.OrderStatus;
import com.printq.entity.PaymentMethod;
import com.printq.entity.PrintOrder;
import com.printq.entity.Shop;
import com.printq.exception.ApiException;
import com.printq.repository.PrintOrderRepository;
import com.printq.repository.ShopRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
public class SalesService {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter SHORT_DAY_FMT = DateTimeFormatter.ofPattern("EEE dd", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_DAY_FMT = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter IST_DATETIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH);

    private final PrintOrderRepository orderRepository;
    private final ShopRepository shopRepository;
    private Clock clock;

    @Autowired
    public SalesService(PrintOrderRepository orderRepository, ShopRepository shopRepository) {
        this(orderRepository, shopRepository, Clock.system(IST));
    }

    public SalesService(PrintOrderRepository orderRepository, ShopRepository shopRepository, Clock clock) {
        this.orderRepository = orderRepository;
        this.shopRepository = shopRepository;
        this.clock = clock;
    }

    /**
     * Allows deterministic clock injection in tests.
     */
    public void setClock(Clock clock) {
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SalesOverviewResponse getSalesOverview(UUID shopId, String rawMode, String rawPeriod) {
        shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));

        String mode = "month".equalsIgnoreCase(rawMode) ? "month" : "week";
        LocalDate today = LocalDate.now(clock.withZone(IST));

        // 1. Fixed summary cards (Today, This Week, This Month)
        PeriodCardDto todayCard = buildSummaryCard(
                shopId, "Today",
                today, today.plusDays(1),
                today.minusDays(1), today,
                1
        );

        LocalDate currentWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int weekElapsedDays = (int) ChronoUnit.DAYS.between(currentWeekStart, today) + 1;
        PeriodCardDto thisWeekCard = buildSummaryCard(
                shopId, "This Week",
                currentWeekStart, currentWeekStart.plusDays(7),
                currentWeekStart.minusWeeks(1), currentWeekStart.minusWeeks(1).plusDays(weekElapsedDays),
                weekElapsedDays
        );

        YearMonth currentYm = YearMonth.from(today);
        YearMonth prevCurrentYm = currentYm.minusMonths(1);
        int monthElapsedDays = today.getDayOfMonth();
        int prevMonthCompDays = Math.min(monthElapsedDays, prevCurrentYm.lengthOfMonth());
        PeriodCardDto thisMonthCard = buildSummaryCard(
                shopId, "This Month",
                currentYm.atDay(1), currentYm.plusMonths(1).atDay(1),
                prevCurrentYm.atDay(1), prevCurrentYm.atDay(1).plusDays(prevMonthCompDays),
                monthElapsedDays
        );

        // 2. Selected period (Week or Month)
        LocalDate selStart;
        LocalDate selEndExcl;
        LocalDate prevStart;
        LocalDate prevEndExcl;
        int comparedDays;
        String selectedPeriod;
        String periodLabel;

        if ("month".equals(mode)) {
            YearMonth selYm = parseMonth(rawPeriod, currentYm);
            YearMonth prevYm = selYm.minusMonths(1);
            selStart = selYm.atDay(1);
            selEndExcl = selYm.plusMonths(1).atDay(1);
            if (selYm.equals(currentYm)) {
                comparedDays = monthElapsedDays;
                int pDays = Math.min(comparedDays, prevYm.lengthOfMonth());
                prevStart = prevYm.atDay(1);
                prevEndExcl = prevYm.atDay(1).plusDays(pDays);
            } else {
                comparedDays = selYm.lengthOfMonth();
                prevStart = prevYm.atDay(1);
                prevEndExcl = prevYm.plusMonths(1).atDay(1);
            }
            selectedPeriod = selYm.toString();
            periodLabel = selYm.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        } else {
            LocalDate anchor = parseDate(rawPeriod, today);
            selStart = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            selEndExcl = selStart.plusDays(7);
            if (selStart.equals(currentWeekStart)) {
                comparedDays = weekElapsedDays;
                prevStart = selStart.minusWeeks(1);
                prevEndExcl = prevStart.plusDays(comparedDays);
            } else {
                comparedDays = 7;
                prevStart = selStart.minusWeeks(1);
                prevEndExcl = selStart;
            }
            selectedPeriod = DATE_FMT.format(selStart);
            periodLabel = selStart.format(MONTH_DAY_FMT) + " – " + selEndExcl.minusDays(1).format(MONTH_DAY_FMT);
        }

        PeriodCardDto selectedSummary = buildSummaryCard(
                shopId, periodLabel,
                selStart, selEndExcl,
                prevStart, prevEndExcl,
                comparedDays
        );

        OffsetDateTime rangeStart = selStart.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime rangeEnd = selEndExcl.atStartOfDay(IST).toOffsetDateTime();

        List<PrintOrder> paidInPeriod = orderRepository.findPaidOrdersInRange(shopId, rangeStart, rangeEnd);
        List<PrintOrder> refundedInPeriod = orderRepository.findRefundedOrdersInRange(shopId, rangeStart, rangeEnd);
        List<DailyRevenuePoint> dailySeries = buildDailySeries(selStart, selEndExcl, mode, paidInPeriod, refundedInPeriod);

        List<PrintOrder> orderRowsRaw = orderRepository.findSalesOrdersInRange(shopId, rangeStart, rangeEnd);
        List<SalesOrderRow> orders = orderRowsRaw.stream().map(SalesService::toSalesOrderRow).toList();

        return new SalesOverviewResponse(
                mode,
                selectedPeriod,
                periodLabel,
                DATE_FMT.format(selStart),
                DATE_FMT.format(selEndExcl.minusDays(1)),
                todayCard,
                thisWeekCard,
                thisMonthCard,
                selectedSummary,
                dailySeries,
                orders
        );
    }

    @Transactional(readOnly = true)
    public CsvExport exportSalesCsv(UUID shopId, String rawMode, String rawPeriod) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
        SalesOverviewResponse overview = getSalesOverview(shopId, rawMode, rawPeriod);

        StringBuilder sb = new StringBuilder();
        sb.append("Date (IST),Token,Customer,Payment Method,Order Status,Payment Status,Gross (INR),Refunded (INR),Net (INR)\n");
        for (SalesOrderRow row : overview.orders()) {
            sb.append(csvCell(row.dateIst())).append(',')
              .append(csvCell(row.tokenNumber())).append(',')
              .append(csvCell(row.customerName() != null ? row.customerName() : "Walk-in Guest")).append(',')
              .append(csvCell(row.paymentMethod().name())).append(',')
              .append(csvCell(row.status().name())).append(',')
              .append(csvCell(row.paymentStatus().name())).append(',')
              .append(formatInrNumeric(row.amountPaise())).append(',')
              .append(formatInrNumeric(row.refundedPaise())).append(',')
              .append(formatInrNumeric(row.netPaise())).append('\n');
        }

        String filename = "printq-sales-" + shop.getSlug() + "-" + overview.selectedPeriod() + ".csv";
        return new CsvExport(filename, sb.toString());
    }

    public record CsvExport(String filename, String content) {}

    private PeriodCardDto buildSummaryCard(
            UUID shopId,
            String label,
            LocalDate curStart,
            LocalDate curEndExcl,
            LocalDate prevStart,
            LocalDate prevEndExcl,
            int comparedDays) {
        PeriodTotals cur = computeTotals(shopId, curStart, curEndExcl);
        PeriodTotals prev = computeTotals(shopId, prevStart, prevEndExcl);
        Double deltaPercent = computeDeltaPercent(cur.netRevenuePaise(), prev.netRevenuePaise());

        return new PeriodCardDto(
                label,
                cur.netRevenuePaise(),
                cur.grossPaidPaise(),
                cur.refundedPaise(),
                cur.onlinePaise(),
                cur.counterPaise(),
                cur.orderCount(),
                prev.netRevenuePaise(),
                prev.orderCount(),
                deltaPercent,
                comparedDays
        );
    }

    private record PeriodTotals(
            long netRevenuePaise,
            long grossPaidPaise,
            long refundedPaise,
            long onlinePaise,
            long counterPaise,
            long orderCount
    ) {}

    private PeriodTotals computeTotals(UUID shopId, LocalDate start, LocalDate endExcl) {
        OffsetDateTime startTs = start.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endTs = endExcl.atStartOfDay(IST).toOffsetDateTime();

        List<PrintOrder> paid = orderRepository.findPaidOrdersInRange(shopId, startTs, endTs);
        List<PrintOrder> refunded = orderRepository.findRefundedOrdersInRange(shopId, startTs, endTs);

        long grossPaid = 0;
        long online = 0;
        long counter = 0;
        long orderCount = 0;

        for (PrintOrder o : paid) {
            grossPaid += o.getTotalPaise();
            if (o.getPaymentMethod() == PaymentMethod.RAZORPAY) {
                online += o.getTotalPaise();
            } else {
                counter += o.getTotalPaise();
            }
            if (o.getStatus() != OrderStatus.CANCELLED) {
                orderCount++;
            }
        }

        long refundedTotal = 0;
        for (PrintOrder o : refunded) {
            refundedTotal += o.getRefundedPaise();
            if (o.getPaymentMethod() == PaymentMethod.RAZORPAY) {
                online -= o.getRefundedPaise();
            } else {
                counter -= o.getRefundedPaise();
            }
        }

        return new PeriodTotals(grossPaid - refundedTotal, grossPaid, refundedTotal, online, counter, orderCount);
    }

    private static List<DailyRevenuePoint> buildDailySeries(
            LocalDate start,
            LocalDate endExcl,
            String mode,
            List<PrintOrder> paidOrders,
            List<PrintOrder> refundedOrders) {
        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        // [0]=online, [1]=counter, [2]=refunded, [3]=orderCount
        for (LocalDate d = start; d.isBefore(endExcl); d = d.plusDays(1)) {
            buckets.put(d, new long[4]);
        }

        for (PrintOrder o : paidOrders) {
            LocalDate day = o.getPaidAt().atZoneSameInstant(IST).toLocalDate();
            long[] b = buckets.get(day);
            if (b == null) continue;
            if (o.getPaymentMethod() == PaymentMethod.RAZORPAY) {
                b[0] += o.getTotalPaise();
            } else {
                b[1] += o.getTotalPaise();
            }
            if (o.getStatus() != OrderStatus.CANCELLED) {
                b[3]++;
            }
        }

        for (PrintOrder o : refundedOrders) {
            LocalDate day = o.getRefundedAt().atZoneSameInstant(IST).toLocalDate();
            long[] b = buckets.get(day);
            if (b == null) continue;
            b[2] += o.getRefundedPaise();
            if (o.getPaymentMethod() == PaymentMethod.RAZORPAY) {
                b[0] -= o.getRefundedPaise();
            } else {
                b[1] -= o.getRefundedPaise();
            }
        }

        List<DailyRevenuePoint> result = new ArrayList<>(buckets.size());
        for (Map.Entry<LocalDate, long[]> e : buckets.entrySet()) {
            LocalDate d = e.getKey();
            long[] b = e.getValue();
            String label = "month".equals(mode) ? String.valueOf(d.getDayOfMonth()) : d.format(SHORT_DAY_FMT);
            long net = b[0] + b[1];
            result.add(new DailyRevenuePoint(DATE_FMT.format(d), label, net, b[0], b[1], b[2], b[3]));
        }
        return result;
    }

    private static SalesOrderRow toSalesOrderRow(PrintOrder o) {
        OffsetDateTime ts = o.getPaidAt() != null ? o.getPaidAt() : o.getRefundedAt();
        String dateIst = ts != null ? ts.atZoneSameInstant(IST).format(IST_DATETIME_FMT) : "";
        int gross = o.getPaidAt() != null ? o.getTotalPaise() : 0;
        int net = gross - o.getRefundedPaise();
        return new SalesOrderRow(
                o.getId(),
                dateIst,
                ts != null ? ts.toString() : o.getCreatedAt().toString(),
                o.getTokenNumber(),
                o.getCustomerName(),
                gross,
                o.getRefundedPaise(),
                net,
                o.getPaymentMethod(),
                o.getStatus(),
                o.getPaymentStatus()
        );
    }

    private static Double computeDeltaPercent(long current, long previous) {
        if (previous == 0) {
            return current == 0 ? 0.0 : null;
        }
        return Math.round(((current - previous) * 1000.0) / previous) / 10.0;
    }

    private static LocalDate parseDate(String raw, LocalDate fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return LocalDate.parse(raw.trim(), DATE_FMT);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Invalid week date format (expected YYYY-MM-DD)");
        }
    }

    private static YearMonth parseMonth(String raw, YearMonth fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return YearMonth.parse(raw.trim());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Invalid month format (expected YYYY-MM)");
        }
    }

    private static String formatInrNumeric(int paise) {
        return String.format(Locale.US, "%.2f", paise / 100.0);
    }

    private static String csvCell(String val) {
        if (val == null) return "";
        String clean = val;
        if (!clean.isEmpty()) {
            char first = clean.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                clean = "'" + clean;
            }
        }
        return "\"" + clean.replace("\"", "\"\"") + "\"";
    }
}
