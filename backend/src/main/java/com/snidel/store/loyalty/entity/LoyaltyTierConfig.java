package com.snidel.store.loyalty.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "loyalty_tiers_config")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class LoyaltyTierConfig {

    @Id
    @Column(name = "tier_code", length = 20)
    private String tierCode;

    @Column(name = "display_name", nullable = false, length = 60)
    private String displayName;

    @Column(name = "min_lifetime_spend", nullable = false, precision = 12, scale = 0)
    private BigDecimal minLifetimeSpend;

    @Column(name = "points_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal pointsMultiplier;

    @Column(name = "early_access_hours", nullable = false)
    private int earlyAccessHours;

    @Column(name = "free_shipping", nullable = false)
    private boolean freeShipping;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}
