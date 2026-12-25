package com.snidel.store.loyalty.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "loyalty_accounts")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoyaltyAccount {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "tier", nullable = false, length = 20)
    private String tier = "SILVER";

    @Column(name = "lifetime_spend", nullable = false, precision = 12, scale = 0)
    private BigDecimal lifetimeSpend = BigDecimal.ZERO;

    @Column(name = "points_balance", nullable = false)
    private int pointsBalance = 0;

    @Column(name = "store_credit_balance", nullable = false, precision = 12, scale = 0)
    private BigDecimal storeCreditBalance = BigDecimal.ZERO;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public LoyaltyAccount(
            Long userId,
            String tier,
            BigDecimal lifetimeSpend,
            int pointsBalance,
            BigDecimal storeCreditBalance
    ) {
        this.userId = userId;
        this.tier = tier != null ? tier : "SILVER";
        this.lifetimeSpend = lifetimeSpend != null ? lifetimeSpend : BigDecimal.ZERO;
        this.pointsBalance = Math.max(0, pointsBalance);
        this.storeCreditBalance = storeCreditBalance != null ? storeCreditBalance : BigDecimal.ZERO;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LoyaltyAccount other)) return false;
        return userId != null && Objects.equals(userId, other.userId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
