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

import java.time.Instant;

@Entity
@Table(name = "loyalty_transactions")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoyaltyTransaction {

    public static final String TYPE_ORDER_EARN = "ORDER_EARN";
    public static final String TYPE_ORDER_REVERSAL = "ORDER_REVERSAL";
    public static final String TYPE_POINT_REDEEM = "POINT_REDEEM";
    public static final String TYPE_ADMIN_ADJUST = "ADMIN_ADJUST";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tx_type", nullable = false, length = 32)
    private String txType;

    @Column(name = "points_delta", nullable = false)
    private int pointsDelta;

    @Column(name = "balance_after", nullable = false)
    private int balanceAfter;

    @Column(name = "reference_code", nullable = false, length = 64)
    private String referenceCode;

    @Column(name = "note", length = 300)
    private String note;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public LoyaltyTransaction(
            Long userId,
            String txType,
            int pointsDelta,
            int balanceAfter,
            String referenceCode,
            String note
    ) {
        this.userId = userId;
        this.txType = txType;
        this.pointsDelta = pointsDelta;
        this.balanceAfter = balanceAfter;
        this.referenceCode = referenceCode;
        this.note = note;
    }
}
