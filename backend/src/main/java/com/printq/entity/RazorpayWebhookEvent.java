package com.printq.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "razorpay_webhook_events")
public class RazorpayWebhookEvent {

    @Id
    @Column(name = "event_id", length = 128)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "razorpay_order_id", length = 100)
    private String razorpayOrderId;

    @Column(name = "processed_at", nullable = false)
    private OffsetDateTime processedAt;

    public RazorpayWebhookEvent() {}

    public RazorpayWebhookEvent(String eventId, String eventType, String razorpayOrderId) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.razorpayOrderId = razorpayOrderId;
        this.processedAt = OffsetDateTime.now();
    }

    public String getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getRazorpayOrderId() { return razorpayOrderId; }
    public OffsetDateTime getProcessedAt() { return processedAt; }
}
