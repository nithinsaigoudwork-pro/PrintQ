package com.printq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderLifecycleIntegrationTest {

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

    @Test
    void orderIdempotencyTenantIsolationStatusLifecycleAndFileDeletion() throws Exception {
        // Register Shop A and Shop B
        String tokenA = registerShop("shopa@printq.test", "Shop A", "shop-a");
        String tokenB = registerShop("shopb@printq.test", "Shop B", "shop-b");

        // Upload a 2-page PDF to Shop A
        byte[] pdfBytes = createSamplePdf(2);
        MvcResult initRes = mockMvc.perform(post("/api/public/shops/shop-a/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"filename":"assignment.pdf","contentType":"application/pdf","sizeBytes":%d}
                                """.formatted(pdfBytes.length)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode initJson = objectMapper.readTree(initRes.getResponse().getContentAsString());
        String objectKey = initJson.get("objectKey").asText();
        String uploadUrl = initJson.get("uploadUrl").asText();

        mockMvc.perform(put(URI.create(uploadUrl))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(pdfBytes))
                .andExpect(status().isOk());

        // Create order with Idempotency-Key
        String orderBody = """
                {
                  "customerName": "Ananya",
                  "paymentMethod": "PAY_AT_COUNTER",
                  "files": [
                    {
                      "objectKey": "%s",
                      "originalFilename": "assignment.pdf",
                      "mode": "STANDARD",
                      "copies": 2,
                      "colorMode": "BW",
                      "sided": "SINGLE",
                      "paperSize": "A4",
                      "orientation": "PORTRAIT",
                      "pageRange": "all"
                    }
                  ]
                }
                """.formatted(objectKey);

        MvcResult orderRes1 = mockMvc.perform(post("/api/public/shops/shop-a/orders")
                        .header("Idempotency-Key", "idem-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenNumber").value("PQ-0001"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.totalPaise").value(800))
                .andReturn();

        JsonNode orderJson1 = objectMapper.readTree(orderRes1.getResponse().getContentAsString());
        String orderId = orderJson1.get("id").asText();
        String guestToken = orderJson1.get("guestToken").asText();
        String fileId = orderJson1.get("files").get(0).get("id").asText();

        // Retry with same Idempotency-Key -> returns same order, no duplicate
        MvcResult orderRes2 = mockMvc.perform(post("/api/public/shops/shop-a/orders")
                        .header("Idempotency-Key", "idem-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson2 = objectMapper.readTree(orderRes2.getResponse().getContentAsString());
        assertEquals(orderId, orderJson2.get("id").asText());
        assertEquals("PQ-0001", orderJson2.get("tokenNumber").asText());

        // Shop B cannot access Shop A's order or file
        mockMvc.perform(patch("/api/shop/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PRINTING\"}"))
                .andExpect(status().isNotFound());

        // Shop A lists paginated orders (VIA_DTO structure + files loaded)
        mockMvc.perform(get("/api/shop/orders?page=0&size=20")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(orderId))
                .andExpect(jsonPath("$.content[0].files[0].id").value(fileId))
                .andExpect(jsonPath("$.page.totalPages").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(20));

        // Shop A gets print-ready file URL
        mockMvc.perform(get("/api/shop/orders/" + orderId + "/files/" + fileId + "/url")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").isNotEmpty());

        // Shop A transitions: RECEIVED -> PRINTING -> READY -> COLLECTED
        mockMvc.perform(patch("/api/shop/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PRINTING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRINTING"));

        mockMvc.perform(patch("/api/shop/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(patch("/api/shop/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COLLECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COLLECTED"))
                .andExpect(jsonPath("$.filesDeleted").value(true));

        // After collection, file URL returns 410 GONE and customer sees filesDeleted=true
        mockMvc.perform(get("/api/shop/orders/" + orderId + "/files/" + fileId + "/url")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isGone());

        mockMvc.perform(get("/api/public/orders/" + guestToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COLLECTED"))
                .andExpect(jsonPath("$.filesDeleted").value(true));

        // Daily summary reflects 1 collected order & 800 paise revenue
        mockMvc.perform(get("/api/shop/orders/summary")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrdersToday").value(1))
                .andExpect(jsonPath("$.collectedCount").value(1))
                .andExpect(jsonPath("$.totalRevenuePaise").value(800));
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
