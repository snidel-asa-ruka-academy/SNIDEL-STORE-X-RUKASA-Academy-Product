package com.snidel.store.gift.entity;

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

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "gift_orders")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GiftOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "gift_token", nullable = false, unique = true, length = 64)
    private String giftToken;

    @Column(name = "sender_user_id")
    private Long senderUserId;

    @Column(name = "sender_name", nullable = false, length = 120)
    private String senderName;

    @Column(name = "recipient_name", nullable = false, length = 120)
    private String recipientName;

    @Column(name = "gift_message", length = 500)
    private String giftMessage;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "selected_variant_id")
    private Long selectedVariantId;

    @Column(name = "recipient_phone", length = 20)
    private String recipientPhone;

    @Column(name = "shipping_address", length = 500)
    private String shippingAddress;

    @Column(name = "edition_code", length = 16)
    private String editionCode;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING_CLAIM";

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public GiftOrder(
            String giftToken,
            Long senderUserId,
            String senderName,
            String recipientName,
            String giftMessage,
            Long productId,
            Long selectedVariantId,
            String recipientPhone,
            String shippingAddress,
            String editionCode,
            String status,
            Instant claimedAt
    ) {
        this.giftToken = giftToken;
        this.senderUserId = senderUserId;
        this.senderName = senderName;
        this.recipientName = recipientName;
        this.giftMessage = giftMessage;
        this.productId = productId;
        this.selectedVariantId = selectedVariantId;
        this.recipientPhone = recipientPhone;
        this.shippingAddress = shippingAddress;
        this.editionCode = editionCode;
        this.status = status != null ? status : "PENDING_CLAIM";
        this.claimedAt = claimedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GiftOrder other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
