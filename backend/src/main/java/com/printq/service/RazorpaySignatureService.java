package com.printq.service;

import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Verifies Razorpay Checkout and Webhook signatures using constant-time HMAC-SHA256.
 */
@Service
public class RazorpaySignatureService {

    public boolean verifyPaymentSignature(
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            String keySecret) {
        if (razorpayOrderId == null || razorpayPaymentId == null || razorpaySignature == null || keySecret == null) {
            return false;
        }
        String payload = razorpayOrderId + "|" + razorpayPaymentId;
        String expected = hmacSha256Hex(payload.getBytes(StandardCharsets.UTF_8), keySecret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                razorpaySignature.trim().getBytes(StandardCharsets.UTF_8));
    }

    public boolean verifyWebhookSignature(byte[] rawBody, String headerSignature, String webhookSecret) {
        if (rawBody == null || headerSignature == null || webhookSecret == null) {
            return false;
        }
        String expected = hmacSha256Hex(rawBody, webhookSecret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                headerSignature.trim().getBytes(StandardCharsets.UTF_8));
    }

    public String hmacSha256Hex(byte[] data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(data);
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 failed", e);
        }
    }
}
