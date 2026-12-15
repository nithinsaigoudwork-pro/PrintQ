package com.printq.repository;

import com.printq.entity.Payment;
import com.printq.entity.PaymentRecordStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByRazorpayOrderId(String razorpayOrderId);
    Optional<Payment> findTopByOrderIdOrderByCreatedAtDesc(UUID orderId);
    Optional<Payment> findTopByOrderIdAndStatusOrderByCreatedAtDesc(UUID orderId, PaymentRecordStatus status);
}
