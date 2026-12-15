package com.printq.entity;

import com.printq.dto.UploadDtos.*;
import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "order_files")
public class OrderFile {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private PrintOrder order;

    @Column(name = "s3_key", length = 512)
    private String s3Key;

    @Column(name = "composite_s3_key", length = 512)
    private String compositeS3Key;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "total_pages", nullable = false)
    private int totalPages;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 32)
    private PrintMode mode;

    @Column(name = "copies", nullable = false)
    private int copies;

    @Enumerated(EnumType.STRING)
    @Column(name = "color_mode", nullable = false, length = 16)
    private ColorMode colorMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "sided", nullable = false, length = 16)
    private Sided sided;

    @Enumerated(EnumType.STRING)
    @Column(name = "paper_size", nullable = false, length = 16)
    private PaperSize paperSize;

    @Enumerated(EnumType.STRING)
    @Column(name = "orientation", nullable = false, length = 16)
    private Orientation orientation;

    @Column(name = "page_range", nullable = false, length = 120)
    private String pageRange;

    @Column(name = "billable_pages", nullable = false)
    private int billablePages;

    @Column(name = "line_total_paise", nullable = false)
    private int lineTotalPaise;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public PrintOrder getOrder() { return order; }
    public void setOrder(PrintOrder order) { this.order = order; }

    public String getS3Key() { return s3Key; }
    public void setS3Key(String s3Key) { this.s3Key = s3Key; }

    public String getCompositeS3Key() { return compositeS3Key; }
    public void setCompositeS3Key(String compositeS3Key) { this.compositeS3Key = compositeS3Key; }

    public String getOriginalFilename() { return originalFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }

    public PrintMode getMode() { return mode; }
    public void setMode(PrintMode mode) { this.mode = mode; }

    public int getCopies() { return copies; }
    public void setCopies(int copies) { this.copies = copies; }

    public ColorMode getColorMode() { return colorMode; }
    public void setColorMode(ColorMode colorMode) { this.colorMode = colorMode; }

    public Sided getSided() { return sided; }
    public void setSided(Sided sided) { this.sided = sided; }

    public PaperSize getPaperSize() { return paperSize; }
    public void setPaperSize(PaperSize paperSize) { this.paperSize = paperSize; }

    public Orientation getOrientation() { return orientation; }
    public void setOrientation(Orientation orientation) { this.orientation = orientation; }

    public String getPageRange() { return pageRange; }
    public void setPageRange(String pageRange) { this.pageRange = pageRange; }

    public int getBillablePages() { return billablePages; }
    public void setBillablePages(int billablePages) { this.billablePages = billablePages; }

    public int getLineTotalPaise() { return lineTotalPaise; }
    public void setLineTotalPaise(int lineTotalPaise) { this.lineTotalPaise = lineTotalPaise; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
}
