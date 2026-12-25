package com.snidel.store.lookbook.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "lookbook_referrals")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LookbookReferral {

    public static final String STATUS_RECORDED = "RECORDED";
    public static final String STATUS_PENDING_COMPLETION = "PENDING_COMPLETION";
    public static final String STATUS_REWARDED = "REWARDED";
    public static final String STATUS_VOIDED = "VOIDED";
    public static final String STATUS_INELIGIBLE_SUBTOTAL = "INELIGIBLE_SUBTOTAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "lookbook_id", nullable = false)
    private Long lookbookId;

    @Column(name = "share_slug", nullable = false, length = 64)
    private String shareSlug;

    @Column(name = "order_code", nullable = false, length = 32)
    private String orderCode;

    @Column(name = "buyer_user_id")
    private Long buyerUserId;

    @Column(name = "reward_voucher_code", length = 50)
    private String rewardVoucherCode;

    @Column(name = "reward_credit_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal rewardCreditAmount = BigDecimal.ZERO;

    @Column(name = "status", nullable = false, length = 20)
    private String status = STATUS_RECORDED;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public LookbookReferral(
            Long lookbookId,
            String shareSlug,
            String orderCode,
            Long buyerUserId,
            String rewardVoucherCode,
            BigDecimal rewardCreditAmount,
            String status
    ) {
        this.lookbookId = lookbookId;
        this.shareSlug = shareSlug;
        this.orderCode = orderCode;
        this.buyerUserId = buyerUserId;
        this.rewardVoucherCode = rewardVoucherCode;
        this.rewardCreditAmount = rewardCreditAmount != null ? rewardCreditAmount : BigDecimal.ZERO;
        this.status = status != null ? status : STATUS_RECORDED;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LookbookReferral other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
