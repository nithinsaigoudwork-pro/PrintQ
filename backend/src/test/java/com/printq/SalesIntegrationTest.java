package com.printq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printq.entity.*;
import com.printq.repository.PrintOrderRepository;
import com.printq.repository.ShopRepository;
import com.printq.service.RazorpayApiClient;
import com.printq.service.RazorpaySignatureService;
import com.printq.service.SalesService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SalesIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static EmbeddedPostgres pg;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) throws IOException {
        pg = EmbeddedPostgres.start();
        registry.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        if (pg != null) {
            pg.close();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private PrintOrderRepository orderRepository;

    @Autowired
    private SalesService salesService;

    @Autowired
    private RazorpaySignatureService signatureService;

    @MockitoBean
    private RazorpayApiClient razorpayApiClient;

    @AfterEach
    void resetClock() {
        salesService.setClock(Clock.system(IST));
    }

    @Test
    void weekAndMonthBoundariesIstAndComparisonsAndAccessControl() throws Exception {
        // Freeze clock to Wednesday 2026-12-16 14:00 IST (3 days into week, 16 days into Dec)
        Instant nowIst = OffsetDateTime.of(2026, 12, 16, 14, 0, 0, 0,
                IST.getRules().getOffset(Instant.now())).toInstant();
        salesService.setClock(Clock.fixed(nowIst, IST));

        String tokenA = registerShop("salesa@printq.test", "Sales Shop A", "sales-shop-a");
        String tokenB = registerShop("salesb@printq.test", "Sales Shop B", "sales-shop-b");
        Shop shopA = shopRepository.findBySlugIgnoreCase("sales-shop-a").orElseThrow();

        // 1. Today (Wed Dec 16, 10:00 IST): 500 paise Razorpay
        insertPaidOrder(shopA.getId(), "PQ-0001", 500, PaymentMethod.RAZORPAY, OrderStatus.READY,
                ist(2026, 12, 16, 10, 0));

        // 2. Monday Dec 14, 01:00 IST (= Dec 13 19:30 UTC - Sunday in UTC, Monday in IST!)
        insertPaidOrder(shopA.getId(), "PQ-0002", 700, PaymentMethod.PAY_AT_COUNTER, OrderStatus.COLLECTED,
                ist(2026, 12, 14, 1, 0));

        // 3. Sunday Dec 13, 23:30 IST -> belongs to LAST week, NOT This Week, NOT first 3 days of last week
        insertPaidOrder(shopA.getId(), "PQ-0003", 900, PaymentMethod.RAZORPAY, OrderStatus.COLLECTED,
                ist(2026, 12, 13, 23, 30));

        // 4. Monday Dec 7, 11:00 IST -> belongs to LAST week AND falls in Mon-Wed (first 3 days) comparison
        insertPaidOrder(shopA.getId(), "PQ-0004", 600, PaymentMethod.PAY_AT_COUNTER, OrderStatus.COLLECTED,
                ist(2026, 12, 7, 11, 0));

        // 5. Dec 1, 00:15 IST (= Nov 30 18:45 UTC - Nov in UTC, Dec in IST!)
        insertPaidOrder(shopA.getId(), "PQ-0005", 1000, PaymentMethod.RAZORPAY, OrderStatus.COLLECTED,
                ist(2026, 12, 1, 0, 15));

        // 6. Nov 10, 12:00 IST -> Nov AND within first 16 days comparison
        insertPaidOrder(shopA.getId(), "PQ-0006", 1100, PaymentMethod.PAY_AT_COUNTER, OrderStatus.COLLECTED,
                ist(2026, 11, 10, 12, 0));

        // 7. Nov 25, 12:00 IST -> Nov, but AFTER day 16 so excluded from 16-day This Month comparison
        insertPaidOrder(shopA.getId(), "PQ-0007", 2000, PaymentMethod.RAZORPAY, OrderStatus.COLLECTED,
                ist(2026, 11, 25, 12, 0));

        // 8. Unpaid & Cancelled orders -> must be excluded
        insertUnpaidOrder(shopA.getId(), "PQ-0008", 9999, PaymentMethod.PAY_AT_COUNTER, OrderStatus.RECEIVED,
                ist(2026, 12, 16, 9, 0));
        insertUnpaidOrder(shopA.getId(), "PQ-0009", 8888, PaymentMethod.PAY_AT_COUNTER, OrderStatus.CANCELLED,
                ist(2026, 12, 16, 9, 30));

        // Verify Shop A overview (week mode)
        mockMvc.perform(get("/api/shop/sales/overview?mode=week")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.netRevenuePaise").value(500))
                .andExpect(jsonPath("$.today.orderCount").value(1))
                // This week: PQ-0001 (500) + PQ-0002 (700) = 1200; prev 3 days (Mon-Wed Dec 7-9): PQ-0004 (600) => +100%
                .andExpect(jsonPath("$.thisWeek.netRevenuePaise").value(1200))
                .andExpect(jsonPath("$.thisWeek.onlinePaise").value(500))
                .andExpect(jsonPath("$.thisWeek.counterPaise").value(700))
                .andExpect(jsonPath("$.thisWeek.orderCount").value(2))
                .andExpect(jsonPath("$.thisWeek.previousRevenuePaise").value(600))
                .andExpect(jsonPath("$.thisWeek.deltaPercent").value(100.0))
                .andExpect(jsonPath("$.thisWeek.comparedDays").value(3))
                // This month (Dec): 500 + 700 + 900 + 600 + 1000 = 3700; prev 16 days (Nov 1-16): 1100
                .andExpect(jsonPath("$.thisMonth.netRevenuePaise").value(3700))
                .andExpect(jsonPath("$.thisMonth.orderCount").value(5))
                .andExpect(jsonPath("$.thisMonth.previousRevenuePaise").value(1100))
                .andExpect(jsonPath("$.thisMonth.comparedDays").value(16))
                .andExpect(jsonPath("$.dailySeries.length()").value(7));

        // Verify past week (2026-12-07..2026-12-13): PQ-0003 (900) + PQ-0004 (600) = 1500
        mockMvc.perform(get("/api/shop/sales/overview?mode=week&period=2026-12-09")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedPeriod").value("2026-12-07"))
                .andExpect(jsonPath("$.selectedSummary.netRevenuePaise").value(1500))
                .andExpect(jsonPath("$.selectedSummary.orderCount").value(2))
                .andExpect(jsonPath("$.selectedSummary.comparedDays").value(7));

        // Verify past month (2026-11): Nov 10 (1100) + Nov 25 (2000) = 3100 (Dec 1 00:15 IST excluded!)
        mockMvc.perform(get("/api/shop/sales/overview?mode=month&period=2026-11")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedSummary.netRevenuePaise").value(3100))
                .andExpect(jsonPath("$.selectedSummary.orderCount").value(2))
                .andExpect(jsonPath("$.dailySeries.length()").value(30));

        // CSV Export contains Shop A's week orders
        mockMvc.perform(get("/api/shop/sales/export?mode=week")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("PQ-0001")))
                .andExpect(content().string(containsString("PQ-0002")));

        // Access control: unauthenticated -> 401; Shop B sees 0 and cannot see Shop A's orders
        mockMvc.perform(get("/api/shop/sales/overview"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/shop/sales/overview?mode=month&period=2026-12")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thisMonth.netRevenuePaise").value(0))
                .andExpect(jsonPath("$.orders.length()").value(0));
    }

    @Test
    void refundsCancelledOrdersPriceSnapshotAndFileDeletionPreservation() throws Exception {
        String token = registerShop("salesrefund@printq.test", "Refund Shop", "sales-refund-shop");

        mockMvc.perform(put("/api/shop/razorpay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"rzp_test_RFD001","keySecret":"sec_rfd_12345","webhookSecret":"wh_rfd_12345"}
                                """))
                .andExpect(status().isOk());

        // 1. Place a Counter order (2 pages * 200 = 400 paise), mark paid manually, collect (deletes files)
        String guestCounter = uploadAndCreateOrder("sales-refund-shop", "PAY_AT_COUNTER", "idem-sr-1");
        String orderCounterId = getOrderId(guestCounter);

        mockMvc.perform(post("/api/shop/orders/" + orderCounterId + "/mark-paid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        mockMvc.perform(patch("/api/shop/orders/" + orderCounterId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COLLECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filesDeleted").value(true));

        // 2. Change shop pricing to 1000 paise/page -> past order must stay 400 paise!
        mockMvc.perform(put("/api/shop/pricing")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bwSinglePaise": 1000,
                                  "bwDoublePaise": 1500,
                                  "colorSinglePaise": 2000,
                                  "colorDoublePaise": 3000,
                                  "a3MultiplierBps": 20000,
                                  "aadhaar2upPaise": 1000,
                                  "passportGridPaise": 3000
                                }
                                """))
                .andExpect(status().isOk());

        // 3. Place a Razorpay order at new price (2 pages * 1000 = 2000 paise), pay & verify, then cancel -> refund subtracted!
        String guestRzp = uploadAndCreateOrder("sales-refund-shop", "RAZORPAY", "idem-sr-2");
        String orderRzpId = getOrderId(guestRzp);

        when(razorpayApiClient.createOrder(eq("rzp_test_RFD001"), eq("sec_rfd_12345"), eq(2000), anyString()))
                .thenReturn(new RazorpayApiClient.CreatedOrder("order_Sr001", 2000, "INR", "created"));

        mockMvc.perform(post("/api/public/orders/" + guestRzp + "/razorpay/create-order"))
                .andExpect(status().isOk());

        String sig = signatureService.hmacSha256Hex(
                "order_Sr001|pay_Sr001".getBytes(StandardCharsets.UTF_8), "sec_rfd_12345");
        mockMvc.perform(post("/api/public/orders/" + guestRzp + "/razorpay/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"razorpayOrderId":"order_Sr001","razorpayPaymentId":"pay_Sr001","razorpaySignature":"%s"}
                                """.formatted(sig)))
                .andExpect(status().isOk());

        when(razorpayApiClient.createRefund("rzp_test_RFD001", "sec_rfd_12345", "pay_Sr001", 2000))
                .thenReturn(new RazorpayApiClient.CreatedRefund("rfnd_Sr001", "pay_Sr001", 2000, "processed"));

        mockMvc.perform(post("/api/shop/orders/" + orderRzpId + "/cancel")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Customer requested cancel\"}"))
                .andExpect(status().isOk());

        // Sales today: Counter order (400) + Razorpay paid (2000) - Refund (2000) = net 400; orderCount = 1 (cancelled excluded!)
        MvcResult res = mockMvc.perform(get("/api/shop/sales/overview?mode=week")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today.grossPaidPaise").value(2400))
                .andExpect(jsonPath("$.today.refundedPaise").value(2000))
                .andExpect(jsonPath("$.today.netRevenuePaise").value(400))
                .andExpect(jsonPath("$.today.counterPaise").value(400))
                .andExpect(jsonPath("$.today.onlinePaise").value(0))
                .andExpect(jsonPath("$.today.orderCount").value(1))
                .andReturn();

        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        assertEquals(2, json.get("orders").size());
    }

    private static OffsetDateTime ist(int y, int m, int d, int h, int min) {
        return OffsetDateTime.of(y, m, d, h, min, 0, 0,
                IST.getRules().getOffset(Instant.now()));
    }

    private void insertPaidOrder(
            UUID shopId, String tokenNumber, int totalPaise,
            PaymentMethod method, OrderStatus status, OffsetDateTime paidAt) {
        PrintOrder o = new PrintOrder();
        o.setShopId(shopId);
        o.setTokenNumber(tokenNumber);
        o.setGuestToken("gt-" + UUID.randomUUID());
        o.setIdempotencyKey("ik-" + UUID.randomUUID());
        o.setPaymentMethod(method);
        o.setPaymentStatus(PaymentStatus.PAID);
        o.setStatus(status);
        o.setTotalPaise(totalPaise);
        o.setPaidAt(paidAt);
        orderRepository.save(o);
    }

    private void insertUnpaidOrder(
            UUID shopId, String tokenNumber, int totalPaise,
            PaymentMethod method, OrderStatus status, OffsetDateTime createdAt) {
        PrintOrder o = new PrintOrder();
        o.setShopId(shopId);
        o.setTokenNumber(tokenNumber);
        o.setGuestToken("gt-" + UUID.randomUUID());
        o.setIdempotencyKey("ik-" + UUID.randomUUID());
        o.setPaymentMethod(method);
        o.setPaymentStatus(PaymentStatus.UNPAID);
        o.setStatus(status);
        o.setTotalPaise(totalPaise);
        orderRepository.save(o);
    }

    private String registerShop(String email, String name, String slug) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"Password123!","shopName":"%s","slug":"%s"}
                                """.formatted(email, name, slug)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private String uploadAndCreateOrder(String slug, String paymentMethod, String idempotencyKey) throws Exception {
        byte[] pdfBytes = createSamplePdf(2);
        MvcResult initRes = mockMvc.perform(post("/api/public/shops/" + slug + "/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"filename\":\"doc.pdf\",\"contentType\":\"application/pdf\",\"sizeBytes\":" + pdfBytes.length + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode initJson = objectMapper.readTree(initRes.getResponse().getContentAsString());
        mockMvc.perform(put(URI.create(initJson.get("uploadUrl").asText()))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(pdfBytes))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/public/shops/" + slug + "/orders")
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "paymentMethod": "%s",
                                  "files": [
                                    {
                                      "objectKey": "%s",
                                      "originalFilename": "doc.pdf",
                                      "mode": "STANDARD",
                                      "copies": 1,
                                      "colorMode": "BW",
                                      "sided": "SINGLE",
                                      "paperSize": "A4",
                                      "orientation": "PORTRAIT",
                                      "pageRange": "all"
                                    }
                                  ]
                                }
                                """.formatted(paymentMethod, initJson.get("objectKey").asText())))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(orderRes.getResponse().getContentAsString()).get("guestToken").asText();
    }

    private String getOrderId(String guestToken) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/public/orders/" + guestToken))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private static byte[] createSamplePdf(int pages) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                doc.addPage(new PDPage());
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            return baos.toByteArray();
        }
    }
}
