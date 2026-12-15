package com.printq.controller;

import com.printq.dto.SalesDtos.SalesOverviewResponse;
import com.printq.security.ShopPrincipal;
import com.printq.service.SalesService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/shop/sales")
public class ShopSalesController {

    private final SalesService salesService;

    public ShopSalesController(SalesService salesService) {
        this.salesService = salesService;
    }

    @GetMapping("/overview")
    public SalesOverviewResponse getOverview(
            @AuthenticationPrincipal ShopPrincipal principal,
            @RequestParam(defaultValue = "week") String mode,
            @RequestParam(required = false) String period) {
        return salesService.getSalesOverview(principal.shopId(), mode, period);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @AuthenticationPrincipal ShopPrincipal principal,
            @RequestParam(defaultValue = "week") String mode,
            @RequestParam(required = false) String period) {
        SalesService.CsvExport csv = salesService.exportSalesCsv(principal.shopId(), mode, period);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + csv.filename() + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.content().getBytes(StandardCharsets.UTF_8));
    }
}
