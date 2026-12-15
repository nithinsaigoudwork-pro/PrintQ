package com.printq.service;

public interface RazorpayApiClient {

    record CreatedOrder(String id, int amountPaise, String currency, String status) {}

    record CreatedRefund(String id, String paymentId, int amountPaise, String status) {}

    CreatedOrder createOrder(String keyId, String keySecret, int amountPaise, String receipt);

    CreatedRefund createRefund(String keyId, String keySecret, String paymentId, int amountPaise);
}
