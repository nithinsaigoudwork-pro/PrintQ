package com.printq.repository;

import com.printq.entity.ShopPricing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ShopPricingRepository extends JpaRepository<ShopPricing, UUID> {
}
