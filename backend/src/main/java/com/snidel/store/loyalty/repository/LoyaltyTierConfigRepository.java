package com.snidel.store.loyalty.repository;

import com.snidel.store.loyalty.entity.LoyaltyTierConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoyaltyTierConfigRepository extends JpaRepository<LoyaltyTierConfig, String> {
    List<LoyaltyTierConfig> findAllByOrderByDisplayOrderAsc();
}
