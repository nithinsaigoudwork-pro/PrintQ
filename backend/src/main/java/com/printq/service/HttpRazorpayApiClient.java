package com.printq.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.printq.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

@Component
public class HttpRazorpayApiClient implements RazorpayApiClient {

    private final RestClient restClient;

    public HttpRazorpayApiClient(@Value("${app.razorpay.base-url:https://api.razorpay.com/v1}") String baseUrl) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .build();
    }

    @Override
    public CreatedOrder createOrder(String keyId, String keySecret, int amountPaise, String receipt) {
        try {
            JsonNode body = restClient.post()
                    .uri("/orders")
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(keyId, keySecret))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "amount", amountPaise,
                            "currency", "INR",
                            "receipt", receipt,
                            "payment_capture", 1
                    ))
                    .retrieve()
                    .body(JsonNode.class);

            if (body == null || !body.hasNonNull("id")) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_ERROR", "Invalid response from Razorpay Orders API");
            }
            return new CreatedOrder(
                    body.get("id").asText(),
                    body.path("amount").asInt(amountPaise),
                    body.path("currency").asText("INR"),
                    body.path("status").asText("created")
            );
        } catch (RestClientException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_ERROR",
                    "Failed to create Razorpay order: " + ex.getMessage());
        }
    }

    @Override
    public CreatedRefund createRefund(String keyId, String keySecret, String paymentId, int amountPaise) {
        try {
            JsonNode body = restClient.post()
                    .uri("/payments/{paymentId}/refunds", paymentId)
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(keyId, keySecret))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", amountPaise))
                    .retrieve()
                    .body(JsonNode.class);

            if (body == null || !body.hasNonNull("id")) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_REFUND_ERROR", "Invalid response from Razorpay Refunds API");
            }
            return new CreatedRefund(
                    body.get("id").asText(),
                    body.path("payment_id").asText(paymentId),
                    body.path("amount").asInt(amountPaise),
                    body.path("status").asText("pending")
            );
        } catch (RestClientException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_REFUND_ERROR",
                    "Failed to initiate Razorpay refund: " + ex.getMessage());
        }
    }

    private static String basicAuth(String keyId, String keySecret) {
        String raw = keyId + ":" + keySecret;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
