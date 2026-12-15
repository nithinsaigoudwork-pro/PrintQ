package com.printq.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "shops")
public class Shop {

    @Id
    private UUID id;

    @Column(name = "owner_email", nullable = false, unique = true, length = 255)
    private String ownerEmail;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "slug", nullable = false, unique = true, length = 80)
    private String slug;

    @Column(name = "is_open", nullable = false)
    private boolean open = true;

    @Column(name = "daily_token_seq", nullable = false)
    private int dailyTokenSeq = 0;

    @Column(name = "token_seq_date", nullable = false)
    private LocalDate tokenSeqDate = LocalDate.now();

    @Column(name = "razorpay_key_id", length = 120)
    private String razorpayKeyId;

    @Column(name = "razorpay_key_secret_enc")
    private String razorpayKeySecretEnc;

    @Column(name = "razorpay_webhook_secret_enc")
    private String razorpayWebhookSecretEnc;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getOwnerEmail() { return ownerEmail; }
    public void setOwnerEmail(String ownerEmail) { this.ownerEmail = ownerEmail; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public boolean isOpen() { return open; }
    public void setOpen(boolean open) { this.open = open; }

    public int getDailyTokenSeq() { return dailyTokenSeq; }
    public void setDailyTokenSeq(int dailyTokenSeq) { this.dailyTokenSeq = dailyTokenSeq; }

    public LocalDate getTokenSeqDate() { return tokenSeqDate; }
    public void setTokenSeqDate(LocalDate tokenSeqDate) { this.tokenSeqDate = tokenSeqDate; }

    public String getRazorpayKeyId() { return razorpayKeyId; }
    public void setRazorpayKeyId(String razorpayKeyId) { this.razorpayKeyId = razorpayKeyId; }

    public String getRazorpayKeySecretEnc() { return razorpayKeySecretEnc; }
    public void setRazorpayKeySecretEnc(String razorpayKeySecretEnc) { this.razorpayKeySecretEnc = razorpayKeySecretEnc; }

    public String getRazorpayWebhookSecretEnc() { return razorpayWebhookSecretEnc; }
    public void setRazorpayWebhookSecretEnc(String razorpayWebhookSecretEnc) { this.razorpayWebhookSecretEnc = razorpayWebhookSecretEnc; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
