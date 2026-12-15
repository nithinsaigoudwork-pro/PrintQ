package com.printq.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "shop_pricing")
public class ShopPricing {

    @Id
    @Column(name = "shop_id")
    private UUID shopId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "shop_id")
    private Shop shop;

    @Column(name = "bw_single_paise", nullable = false)
    private int bwSinglePaise = 200;

    @Column(name = "bw_double_paise", nullable = false)
    private int bwDoublePaise = 300;

    @Column(name = "color_single_paise", nullable = false)
    private int colorSinglePaise = 1000;

    @Column(name = "color_double_paise", nullable = false)
    private int colorDoublePaise = 1800;

    @Column(name = "a3_multiplier_bps", nullable = false)
    private int a3MultiplierBps = 20000;

    @Column(name = "aadhaar_2up_paise", nullable = false)
    private int aadhaar2upPaise = 1000;

    @Column(name = "passport_grid_paise", nullable = false)
    private int passportGridPaise = 3000;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = OffsetDateTime.now();
    }

    public UUID getShopId() { return shopId; }
    public void setShopId(UUID shopId) { this.shopId = shopId; }

    public Shop getShop() { return shop; }
    public void setShop(Shop shop) { this.shop = shop; }

    public int getBwSinglePaise() { return bwSinglePaise; }
    public void setBwSinglePaise(int bwSinglePaise) { this.bwSinglePaise = bwSinglePaise; }

    public int getBwDoublePaise() { return bwDoublePaise; }
    public void setBwDoublePaise(int bwDoublePaise) { this.bwDoublePaise = bwDoublePaise; }

    public int getColorSinglePaise() { return colorSinglePaise; }
    public void setColorSinglePaise(int colorSinglePaise) { this.colorSinglePaise = colorSinglePaise; }

    public int getColorDoublePaise() { return colorDoublePaise; }
    public void setColorDoublePaise(int colorDoublePaise) { this.colorDoublePaise = colorDoublePaise; }

    public int getA3MultiplierBps() { return a3MultiplierBps; }
    public void setA3MultiplierBps(int a3MultiplierBps) { this.a3MultiplierBps = a3MultiplierBps; }

    public int getAadhaar2upPaise() { return aadhaar2upPaise; }
    public void setAadhaar2upPaise(int aadhaar2upPaise) { this.aadhaar2upPaise = aadhaar2upPaise; }

    public int getPassportGridPaise() { return passportGridPaise; }
    public void setPassportGridPaise(int passportGridPaise) { this.passportGridPaise = passportGridPaise; }

    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
