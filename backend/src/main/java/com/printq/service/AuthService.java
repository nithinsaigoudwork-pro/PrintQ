package com.printq.service;

import com.printq.dto.AuthDtos.AuthResponse;
import com.printq.dto.AuthDtos.LoginRequest;
import com.printq.dto.AuthDtos.RegisterRequest;
import com.printq.entity.Shop;
import com.printq.entity.ShopPricing;
import com.printq.exception.ApiException;
import com.printq.repository.ShopPricingRepository;
import com.printq.repository.ShopRepository;
import com.printq.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final ShopRepository shopRepository;
    private final ShopPricingRepository pricingRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            ShopRepository shopRepository,
            ShopPricingRepository pricingRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.shopRepository = shopRepository;
        this.pricingRepository = pricingRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        String slug = req.slug().trim().toLowerCase(Locale.ROOT);

        if (shopRepository.existsByOwnerEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "An account with this email already exists");
        }
        if (shopRepository.existsBySlugIgnoreCase(slug)) {
            throw new ApiException(HttpStatus.CONFLICT, "SLUG_EXISTS", "This shop short link is already taken");
        }

        Shop shop = new Shop();
        shop.setOwnerEmail(email);
        shop.setPasswordHash(passwordEncoder.encode(req.password()));
        shop.setName(req.shopName().trim());
        shop.setSlug(slug);
        shop.setOpen(true);
        shop = shopRepository.save(shop);

        ShopPricing pricing = new ShopPricing();
        pricing.setShop(shop);
        pricingRepository.save(pricing);

        String token = jwtService.generateToken(shop.getId(), shop.getOwnerEmail());
        return new AuthResponse(token, shop.getId(), shop.getName(), shop.getSlug(), shop.getOwnerEmail());
    }

    public AuthResponse login(LoginRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        Shop shop = shopRepository.findByOwnerEmailIgnoreCase(email)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password"));

        if (!passwordEncoder.matches(req.password(), shop.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }

        String token = jwtService.generateToken(shop.getId(), shop.getOwnerEmail());
        return new AuthResponse(token, shop.getId(), shop.getName(), shop.getSlug(), shop.getOwnerEmail());
    }
}
