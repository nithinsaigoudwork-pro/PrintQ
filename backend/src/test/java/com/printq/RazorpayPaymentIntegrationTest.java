package com.printq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printq.entity.Shop;
import com.printq.repository.ShopRepository;
import com.printq.service.RazorpayApiClient;
import com.printq.service.RazorpaySignatureService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterAll;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RazorpayPaymentIntegrationTest {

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
    private RazorpaySignatureService signatureService;

    @MockitoBean
    private RazorpayApiClient razorpayApiClient;

    @Test
    void testModeValidationEncryptedSecretsAndCheckoutVerification() throws Exception {
        String token = registerShop("rzp1@printq.test", "RZP Shop 1", "rzp-shop-1");

        // 1. Live keys rejected
        mockMvc.perform(put("/api/shop/razorpay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"rzp_live_123456","keySecret":"secret_123456","webhookSecret":"whsec_123456"}
                                """))
                .andExpect(status().isBadRequest());

        // 2. Test keys accepted and encrypted at rest, never returned
        mockMvc.perform(put("/api/shop/razorpay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"rzp_test_ABC123","keySecret":"test_key_secret_99","webhookSecret":"test_wh_secret_99"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.keyId").value("rzp_test_ABC123"))
                .andExpect(jsonPath("$.keySecret").doesNotExist());

        Shop shop = shopRepository.findBySlugIgnoreCase("rzp-shop-1").orElseThrow();
        assertNotEquals("test_key_secret_99", shop.getRazorpayKeySecretEnc());
        assertNotEquals("test_wh_secret_99", shop.getRazorpayWebhookSecretEnc());

        // 3. Create order with RAZORPAY
        String guestToken = createRazorpayPrintOrder("rzp-shop-1", "idem-rzp-1");

        when(razorpayApiClient.createOrder(eq("rzp_test_ABC123"), eq("test_key_secret_99"), eq(400), anyString()))
                .thenReturn(new RazorpayApiClient.CreatedOrder("order_RzpTest001", 400, "INR", "created"));

        mockMvc.perform(post("/api/public/orders/" + guestToken + "/razorpay/create-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.razorpayOrderId").value("order_RzpTest001"))
                .andExpect(jsonPath("$.amountPaise").value(400));

        // 4. Invalid signature rejected; order stays AWAITING_PAYMENT
        mockMvc.perform(post("/api/public/orders/" + guestToken + "/razorpay/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"razorpayOrderId":"order_RzpTest001","razorpayPaymentId":"pay_001","razorpaySignature":"bad_sig"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));

        mockMvc.perform(get("/api/public/orders/" + guestToken))
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"));

        // 5. Valid signature marks PAID & moves to RECEIVED
        String validSig = signatureService.hmacSha256Hex(
                "order_RzpTest001|pay_001".getBytes(StandardCharsets.UTF_8), "test_key_secret_99");

        mockMvc.perform(post("/api/public/orders/" + guestToken + "/razorpay/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"razorpayOrderId":"order_RzpTest001","razorpayPaymentId":"pay_001","razorpaySignature":"%s"}
                                """.formatted(validSig)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // 6. Cancel paid order triggers automatic Razorpay refund
        MvcResult orderResp = mockMvc.perform(get("/api/public/orders/" + guestToken)).andReturn();
        String orderId = objectMapper.readTree(orderResp.getResponse().getContentAsString()).get("id").asText();

        when(razorpayApiClient.createRefund("rzp_test_ABC123", "test_key_secret_99", "pay_001", 400))
                .thenReturn(new RazorpayApiClient.CreatedRefund("rfnd_001", "pay_001", 400, "pending"));

        mockMvc.perform(post("/api/shop/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Out of paper\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/public/orders/" + guestToken))
                .andExpect(jsonPath("$.paymentStatus").value("REFUND_PENDING"));

        // 7. Signed refund.processed webhook updates paymentStatus -> REFUNDED
        String refundWh = """
                {"event":"refund.processed","payload":{"refund":{"entity":{"id":"rfnd_001","order_id":"order_RzpTest001"}}}}
                """;
        String refundWhSig = signatureService.hmacSha256Hex(refundWh.getBytes(StandardCharsets.UTF_8), "test_wh_secret_99");
        mockMvc.perform(post("/api/webhooks/razorpay")
                        .header("X-Razorpay-Signature", refundWhSig)
                        .header("X-Razorpay-Event-Id", "evt_refund_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundWh))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/public/orders/" + guestToken))
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));
    }

    @Test
    void webhookIdempotencyLatePaymentAndFailedFallback() throws Exception {
        registerShop("rzp2@printq.test", "RZP Shop 2", "rzp-shop-2");
        String token = login("rzp2@printq.test", "Password123!");

        mockMvc.perform(put("/api/shop/razorpay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keyId":"rzp_test_XYZ789","keySecret":"sec_xyz_1234","webhookSecret":"wh_xyz_1234"}
                                """))
                .andExpect(status().isOk());

        // Case A: Customer closes browser, webhook reconciles late payment idempotently
        String guestA = createRazorpayPrintOrder("rzp-shop-2", "idem-late-1");
        when(razorpayApiClient.createOrder(eq("rzp_test_XYZ789"), eq("sec_xyz_1234"), eq(400), anyString()))
                .thenReturn(new RazorpayApiClient.CreatedOrder("order_Late001", 400, "INR", "created"));

        mockMvc.perform(post("/api/public/orders/" + guestA + "/razorpay/create-order"))
                .andExpect(status().isOk());

        String paidPayload = """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_Late001","order_id":"order_Late001"}}}}
                """;
        // Invalid webhook signature rejected
        mockMvc.perform(post("/api/webhooks/razorpay")
                        .header("X-Razorpay-Signature", "tampered")
                        .header("X-Razorpay-Event-Id", "evt_late_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paidPayload))
                .andExpect(status().isUnauthorized());

        String validWhSig = signatureService.hmacSha256Hex(paidPayload.getBytes(StandardCharsets.UTF_8), "wh_xyz_1234");
        // Deliver webhook twice with same event ID
        mockMvc.perform(post("/api/webhooks/razorpay")
                        .header("X-Razorpay-Signature", validWhSig)
                        .header("X-Razorpay-Event-Id", "evt_late_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paidPayload))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/webhooks/razorpay")
                        .header("X-Razorpay-Signature", validWhSig)
                        .header("X-Razorpay-Event-Id", "evt_late_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paidPayload))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/public/orders/" + guestA))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // Case B: Payment fails -> customer switches to Pay at Counter
        String guestB = createRazorpayPrintOrder("rzp-shop-2", "idem-fail-1");
        when(razorpayApiClient.createOrder(eq("rzp_test_XYZ789"), eq("sec_xyz_1234"), eq(400), anyString()))
                .thenReturn(new RazorpayApiClient.CreatedOrder("order_Fail001", 400, "INR", "created"));

        mockMvc.perform(post("/api/public/orders/" + guestB + "/razorpay/create-order"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/public/orders/" + guestB + "/razorpay/mark-failed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpayOrderId\":\"order_Fail001\",\"reason\":\"Bank declined\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"));

        mockMvc.perform(post("/api/public/orders/" + guestB + "/pay-at-counter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("PAY_AT_COUNTER"))
                .andExpect(jsonPath("$.status").value("RECEIVED"));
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

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private String createRazorpayPrintOrder(String slug, String idempotencyKey) throws Exception {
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
                                  "paymentMethod": "RAZORPAY",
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
                                """.formatted(initJson.get("objectKey").asText())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andReturn();

        return objectMapper.readTree(orderRes.getResponse().getContentAsString()).get("guestToken").asText();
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
