package com.snidel.store.loyalty.entity;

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
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "store_credit_transactions")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StoreCreditTransaction {

    public static final String TYPE_RETURN_REFUND = "RETURN_REFUND";
    public static final String TYPE_REFERRAL_REWARD = "REFERRAL_REWARD";
    public static final String TYPE_GIFT_REFUND = "GIFT_REFUND";
    public static final String TYPE_POINT_REDEEM = "POINT_REDEEM";
    public static final String TYPE_CHECKOUT_SPEND = "CHECKOUT_SPEND";
    public static final String TYPE_CHECKOUT_REFUND = "CHECKOUT_REFUND";
    public static final String TYPE_ADMIN_ADJUST = "ADMIN_ADJUST";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tx_type", nullable = false, length = 32)
    private String txType;

    @Column(name = "amount_delta", nullable = false, precision = 12, scale = 0)
    private BigDecimal amountDelta;

    @Column(name = "balance_after", nullable = false, precision = 12, scale = 0)
    private BigDecimal balanceAfter;

    @Column(name = "reference_code", nullable = false, length = 64)
    private String referenceCode;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "note", length = 300)
    private String note;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public StoreCreditTransaction(
            Long userId,
            String txType,
            BigDecimal amountDelta,
            BigDecimal balanceAfter,
            String referenceCode,
            Long actorUserId,
            String note
    ) {
        this.userId = userId;
        this.txType = txType;
        this.amountDelta = amountDelta;
        this.balanceAfter = balanceAfter;
        this.referenceCode = referenceCode;
        this.actorUserId = actorUserId;
        this.note = note;
    }
}
