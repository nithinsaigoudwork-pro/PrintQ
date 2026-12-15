package com.printq.controller;

import com.printq.dto.ShopDtos.PublicShopResponse;
import com.printq.service.ShopService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/shops")
public class PublicShopController {

    private final ShopService shopService;

    public PublicShopController(ShopService shopService) {
        this.shopService = shopService;
    }

    @GetMapping("/{slug}")
    public PublicShopResponse getShop(@PathVariable String slug) {
        return shopService.getPublicShopBySlug(slug);
    }
}
