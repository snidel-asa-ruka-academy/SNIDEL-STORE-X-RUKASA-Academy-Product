package com.snidel.store.order.entity;

import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "orders")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_code", nullable = false, unique = true, length = 32)
    private String orderCode;

    @Column(name = "order_type", nullable = false, length = 20)
    private String orderType = "STANDARD";

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "guest_email", length = 255)
    private String guestEmail;

    @Column(name = "guest_phone", length = 20)
    private String guestPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    @Column(name = "payment_expires_at")
    private Instant paymentExpiresAt;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 0)
    private BigDecimal subtotal;

    @Column(name = "shipping_fee", nullable = false, precision = 12, scale = 0)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal totalAmount;

    @Column(name = "deposit_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal depositAmount = BigDecimal.ZERO;

    @Column(name = "remaining_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal remainingAmount = BigDecimal.ZERO;

    @Column(name = "balance_due_at")
    private Instant balanceDueAt;

    @Column(name = "recipient_name", nullable = false, length = 150)
    private String recipientName;

    @Column(name = "recipient_phone", nullable = false, length = 20)
    private String recipientPhone;

    @Column(name = "shipping_address_snapshot", nullable = false, length = 500)
    private String shippingAddressSnapshot;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by", length = 20)
    private ActorType cancelledBy;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "voucher_code", length = 50)
    private String voucherCode;

    @Column(name = "store_credit_used", nullable = false, precision = 12, scale = 0)
    private BigDecimal storeCreditUsed = BigDecimal.ZERO;

    @Column(name = "points_earned", nullable = false)
    private int pointsEarned = 0;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public Order(
            String orderCode,
            Long userId,
            String guestEmail,
            String guestPhone,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            Instant paymentExpiresAt,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            String recipientName,
            String recipientPhone,
            String shippingAddressSnapshot,
            String note,
            String idempotencyKey,
            String voucherCode,
            String orderType,
            BigDecimal depositAmount,
            BigDecimal remainingAmount,
            Instant balanceDueAt
    ) {
        this.orderCode = orderCode;
        this.userId = userId;
        this.guestEmail = guestEmail;
        this.guestPhone = guestPhone;
        this.status = status != null ? status : OrderStatus.PENDING;
        this.paymentMethod = paymentMethod;
        this.paymentStatus = paymentStatus != null ? paymentStatus : PaymentStatus.UNPAID;
        this.paymentExpiresAt = paymentExpiresAt;
        this.subtotal = subtotal;
        this.shippingFee = shippingFee != null ? shippingFee : BigDecimal.ZERO;
        this.discountAmount = discountAmount != null ? discountAmount : BigDecimal.ZERO;
        this.totalAmount = totalAmount;
        this.recipientName = recipientName;
        this.recipientPhone = recipientPhone;
        this.shippingAddressSnapshot = shippingAddressSnapshot;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.voucherCode = voucherCode;
        this.orderType = orderType != null ? orderType : "STANDARD";
        this.depositAmount = depositAmount != null ? depositAmount : BigDecimal.ZERO;
        this.remainingAmount = remainingAmount != null ? remainingAmount : BigDecimal.ZERO;
        this.balanceDueAt = balanceDueAt;
    }

    public Order(
            String orderCode,
            Long userId,
            String guestEmail,
            String guestPhone,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            Instant paymentExpiresAt,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            String recipientName,
            String recipientPhone,
            String shippingAddressSnapshot,
            String note,
            String idempotencyKey,
            String voucherCode
    ) {
        this(orderCode, userId, guestEmail, guestPhone, status, paymentMethod, paymentStatus,
                paymentExpiresAt, subtotal, shippingFee, discountAmount, totalAmount, recipientName,
                recipientPhone, shippingAddressSnapshot, note, idempotencyKey, voucherCode,
                null, null, null, null);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Order other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
