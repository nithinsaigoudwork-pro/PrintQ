package com.printq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printq.service.PrintComposerService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.apache.pdfbox.Loader;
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

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UploadAndComposerIntegrationTest {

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
    private PrintComposerService composerService;

    @Test
    void directUploadMagicByteValidationAndQuoteFlow() throws Exception {
        // Register a shop
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "uploadshop@printq.test",
                                  "password": "Password123!",
                                  "shopName": "Upload Test Shop",
                                  "slug": "upload-test-shop"
                                }
                                """))
                .andExpect(status().isCreated());

        // Create a real 3-page PDF in memory
        byte[] pdfBytes = createSamplePdf(3);

        // 1. Init upload
        MvcResult initRes = mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "filename": "notes.pdf",
                                  "contentType": "application/pdf",
                                  "sizeBytes": %d
                                }
                                """.formatted(pdfBytes.length)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.objectKey").isNotEmpty())
                .andExpect(jsonPath("$.uploadUrl").isNotEmpty())
                .andExpect(jsonPath("$.fallbackUploadUrl").isNotEmpty())
                .andReturn();

        JsonNode initJson = objectMapper.readTree(initRes.getResponse().getContentAsString());
        String objectKey = initJson.get("objectKey").asText();
        String uploadUrl = initJson.get("uploadUrl").asText();

        // 2. Upload bytes to presigned URL
        mockMvc.perform(put(URI.create(uploadUrl))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(pdfBytes))
                .andExpect(status().isOk());

        // 3. Confirm upload -> extracts 3 pages
        mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectKey\": \"" + objectKey + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.totalPages").value(3));

        // 4. Spoofed PDF rejected on confirm
        byte[] fakeBytes = "NOT A REAL PDF".getBytes();
        MvcResult fakeInit = mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "filename": "evil.pdf",
                                  "contentType": "application/pdf",
                                  "sizeBytes": %d
                                }
                                """.formatted(fakeBytes.length)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode fakeJson = objectMapper.readTree(fakeInit.getResponse().getContentAsString());
        mockMvc.perform(put(URI.create(fakeJson.get("uploadUrl").asText()))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(fakeBytes))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectKey\": \"" + fakeJson.get("objectKey").asText() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"));

        // 5. Quote endpoint
        mockMvc.perform(post("/api/public/shops/upload-test-shop/quote")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "items": [
                                    {
                                      "mode": "STANDARD",
                                      "copies": 2,
                                      "colorMode": "BW",
                                      "sided": "SINGLE",
                                      "paperSize": "A4",
                                      "orientation": "PORTRAIT",
                                      "pageRange": "1-2",
                                      "totalPages": 3
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaise").value(800));

        // 6. Direct fallback upload endpoint works too
        MvcResult fbInit = mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "filename": "fallback.pdf",
                                  "contentType": "application/pdf",
                                  "sizeBytes": %d
                                }
                                """.formatted(pdfBytes.length)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode fbJson = objectMapper.readTree(fbInit.getResponse().getContentAsString());
        mockMvc.perform(put(URI.create(fbJson.get("fallbackUploadUrl").asText()))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(pdfBytes))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/public/shops/upload-test-shop/uploads/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectKey\": \"" + fbJson.get("objectKey").asText() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void composesAadhaar2UpAndPassportGridPdfs() throws Exception {
        byte[] png = createSamplePng();

        byte[] aadhaarPdf = composerService.composeAadhaar2Up(png, "image/png", png, "image/png");
        try (PDDocument doc = Loader.loadPDF(aadhaarPdf)) {
            assertEquals(1, doc.getNumberOfPages());
        }

        byte[] passportPdf = composerService.composePassportGrid(png, "image/png");
        try (PDDocument doc = Loader.loadPDF(passportPdf)) {
            assertEquals(1, doc.getNumberOfPages());
        }
    }

    @Test
    void shopOwnerPrintFileAccessControl() throws Exception {
        MvcResult shopARes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "printa@printq.test",
                                  "password": "Password123!",
                                  "shopName": "Print Shop A",
                                  "slug": "print-shop-a"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String shopAToken = objectMapper.readTree(shopARes.getResponse().getContentAsString()).get("token").asText();

        MvcResult shopBRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "printb@printq.test",
                                  "password": "Password123!",
                                  "shopName": "Print Shop B",
                                  "slug": "print-shop-b"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String shopBToken = objectMapper.readTree(shopBRes.getResponse().getContentAsString()).get("token").asText();

        byte[] pdfBytes = createSamplePdf(2);

        MvcResult initRes = mockMvc.perform(post("/api/public/shops/print-shop-a/uploads/init")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "filename": "doc.pdf",
                                  "contentType": "application/pdf",
                                  "sizeBytes": %d
                                }
                                """.formatted(pdfBytes.length)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode initJson = objectMapper.readTree(initRes.getResponse().getContentAsString());
        String objectKey = initJson.get("objectKey").asText();

        mockMvc.perform(put(URI.create(initJson.get("uploadUrl").asText()))
                        .contentType(MediaType.APPLICATION_PDF)
                        .content(pdfBytes))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/public/shops/print-shop-a/uploads/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectKey\": \"" + objectKey + "\"}"))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/public/shops/print-shop-a/orders")
                        .header("Idempotency-Key", "idem-print-access-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Guest",
                                  "paymentMethod": "PAY_AT_COUNTER",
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
                                """.formatted(objectKey)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.get("id").asText();
        String fileId = orderJson.get("files").get(0).get("id").asText();

        // Logged-out / customer user cannot access either endpoint
        mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/url", orderId, fileId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/content", orderId, fileId))
                .andExpect(status().isUnauthorized());

        // Different shop owner cannot access Shop A's file
        mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/url", orderId, fileId)
                        .header("Authorization", "Bearer " + shopBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/content", orderId, fileId)
                        .header("Authorization", "Bearer " + shopBToken))
                .andExpect(status().isNotFound());

        // Owning shop can get signed URL and content bytes
        mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/url", orderId, fileId)
                        .header("Authorization", "Bearer " + shopAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").isNotEmpty());

        MvcResult contentRes = mockMvc.perform(get("/api/shop/orders/{orderId}/files/{fileId}/content", orderId, fileId)
                        .header("Authorization", "Bearer " + shopAToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andReturn();
        assertArrayEquals(pdfBytes, contentRes.getResponse().getContentAsByteArray());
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

    private static byte[] createSamplePng() throws IOException {
        BufferedImage img = new BufferedImage(200, 140, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 140);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
