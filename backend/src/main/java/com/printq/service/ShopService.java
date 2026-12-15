package com.printq.service;

import com.printq.dto.ShopDtos.PublicShopResponse;
import com.printq.dto.ShopDtos.ShopPricingDto;
import com.printq.dto.ShopDtos.ShopProfileResponse;
import com.printq.entity.Shop;
import com.printq.entity.ShopPricing;
import com.printq.exception.ApiException;
import com.printq.repository.ShopPricingRepository;
import com.printq.repository.ShopRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ShopService {

    private final ShopRepository shopRepository;
    private final ShopPricingRepository pricingRepository;

    public ShopService(ShopRepository shopRepository, ShopPricingRepository pricingRepository) {
        this.shopRepository = shopRepository;
        this.pricingRepository = pricingRepository;
    }

    @Transactional(readOnly = true)
    public ShopProfileResponse getOwnShop(UUID shopId) {
        Shop shop = findShopOrThrow(shopId);
        ShopPricing pricing = findPricingOrThrow(shopId);
        return new ShopProfileResponse(
                shop.getId(),
                shop.getName(),
                shop.getSlug(),
                shop.getOwnerEmail(),
                shop.isOpen(),
                isRazorpayConfigured(shop),
                toDto(pricing)
        );
    }

    @Transactional
    public ShopProfileResponse updateOpenStatus(UUID shopId, boolean open) {
        Shop shop = findShopOrThrow(shopId);
        shop.setOpen(open);
        shopRepository.save(shop);
        return getOwnShop(shopId);
    }

    @Transactional
    public ShopPricingDto updatePricing(UUID shopId, ShopPricingDto dto) {
        ShopPricing pricing = findPricingOrThrow(shopId);
        pricing.setBwSinglePaise(dto.bwSinglePaise());
        pricing.setBwDoublePaise(dto.bwDoublePaise());
        pricing.setColorSinglePaise(dto.colorSinglePaise());
        pricing.setColorDoublePaise(dto.colorDoublePaise());
        pricing.setA3MultiplierBps(dto.a3MultiplierBps());
        pricing.setAadhaar2upPaise(dto.aadhaar2upPaise());
        pricing.setPassportGridPaise(dto.passportGridPaise());
        pricingRepository.save(pricing);
        return toDto(pricing);
    }

    @Transactional(readOnly = true)
    public PublicShopResponse getPublicShopBySlug(String slug) {
        Shop shop = shopRepository.findBySlugIgnoreCase(slug.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Print shop not found"));
        ShopPricing pricing = findPricingOrThrow(shop.getId());
        return new PublicShopResponse(
                shop.getId(),
                shop.getName(),
                shop.getSlug(),
                shop.isOpen(),
                isRazorpayConfigured(shop),
                toDto(pricing)
        );
    }

    private Shop findShopOrThrow(UUID shopId) {
        return shopRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SHOP_NOT_FOUND", "Shop not found"));
    }

    private ShopPricing findPricingOrThrow(UUID shopId) {
        return pricingRepository.findById(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PRICING_NOT_FOUND", "Shop pricing not found"));
    }

    private static boolean isRazorpayConfigured(Shop shop) {
        return shop.getRazorpayKeyId() != null && !shop.getRazorpayKeyId().isBlank()
                && shop.getRazorpayKeySecretEnc() != null && !shop.getRazorpayKeySecretEnc().isBlank();
    }

    public static ShopPricingDto toDto(ShopPricing p) {
        return new ShopPricingDto(
                p.getBwSinglePaise(),
                p.getBwDoublePaise(),
                p.getColorSinglePaise(),
                p.getColorDoublePaise(),
                p.getA3MultiplierBps(),
                p.getAadhaar2upPaise(),
                p.getPassportGridPaise()
        );
    }
}
