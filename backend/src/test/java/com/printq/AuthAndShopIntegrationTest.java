package com.printq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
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

import java.io.IOException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndShopIntegrationTest {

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
    void registerLoginToggleAndPricingFlow() throws Exception {
        // 1. Register shop
        String registerJson = """
                {
                  "email": "owner1@printq.test",
                  "password": "Password123!",
                  "shopName": "Campus Copy Center",
                  "slug": "campus-copy"
                }
                """;

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.slug").value("campus-copy"))
                .andReturn();

        JsonNode regNode = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String token = regNode.get("token").asText();

        // 2. Duplicate slug rejected
        String dupSlugJson = """
                {
                  "email": "other@printq.test",
                  "password": "Password123!",
                  "shopName": "Other Shop",
                  "slug": "campus-copy"
                }
                """;
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dupSlugJson))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_EXISTS"));

        // 3. Unauthenticated access blocked
        mockMvc.perform(get("/api/shop/me"))
                .andExpect(status().isUnauthorized());

        // 4. Login works and bad password fails
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner1@printq.test\",\"password\":\"wrongpass\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner1@printq.test\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        // 5. Toggle shop closed & update pricing
        mockMvc.perform(patch("/api/shop/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"open\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false));

        String pricingJson = """
                {
                  "bwSinglePaise": 250,
                  "bwDoublePaise": 400,
                  "colorSinglePaise": 1200,
                  "colorDoublePaise": 2000,
                  "a3MultiplierBps": 20000,
                  "aadhaar2upPaise": 1500,
                  "passportGridPaise": 3500
                }
                """;
        mockMvc.perform(put("/api/shop/pricing")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pricingJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bwSinglePaise").value(250));

        // 6. Public shop endpoint reflects updates and hides private fields
        mockMvc.perform(get("/api/public/shops/campus-copy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Campus Copy Center"))
                .andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.pricing.bwSinglePaise").value(250))
                .andExpect(jsonPath("$.ownerEmail").doesNotExist());
    }

    @Test
    void healthEndpointSecurityHeadersAndCorsAuthChecks() throws Exception {
        // 1. /health returns UP with security headers
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));

        // 2. OPTIONS preflight and POST /api/auth/register from Vercel origin succeed even with stale Bearer header
        mockMvc.perform(options("/api/auth/register")
                        .header("Origin", "https://print-q-snowy.vercel.app")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://print-q-snowy.vercel.app"));

        mockMvc.perform(post("/api/auth/register")
                        .header("Origin", "https://print-q-snowy.vercel.app")
                        .header("Authorization", "Bearer stale.invalid.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "cors@printq.test",
                                  "password": "Password123!",
                                  "shopName": "CORS Shop",
                                  "slug": "cors-shop"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://print-q-snowy.vercel.app"))
                .andExpect(jsonPath("$.token").isNotEmpty());

        mockMvc.perform(post("/api/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Authorization", "Bearer stale.invalid.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cors@printq.test\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        // 3. Disallowed origin is rejected with 403
        mockMvc.perform(post("/api/auth/register")
                        .header("Origin", "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "evil@printq.test",
                                  "password": "Password123!",
                                  "shopName": "Evil Shop",
                                  "slug": "evil-shop"
                                }
                                """))
                .andExpect(status().isForbidden());
    }
}
