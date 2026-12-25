package com.snidel.store.order.entity;

import com.snidel.store.order.domain.ShipmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "shipments")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "carrier", nullable = false, length = 40)
    private String carrier;

    @Column(name = "tracking_code", length = 64)
    private String trackingCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ShipmentStatus status = ShipmentStatus.CREATED;

    @Column(name = "shipping_fee_actual", nullable = false, precision = 12, scale = 0)
    private BigDecimal shippingFeeActual = BigDecimal.ZERO;

    @Column(name = "cod_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal codAmount = BigDecimal.ZERO;

    @Column(name = "cod_collected_at")
    private Instant codCollectedAt;

    @Column(name = "cod_remitted_at")
    private Instant codRemittedAt;

    @Column(name = "shipped_at")
    private Instant shippedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "provider_order_code", length = 64)
    private String providerOrderCode;

    @Column(name = "label_url", length = 500)
    private String labelUrl;

    @Column(name = "raw_status", length = 40)
    private String rawStatus;

    @Column(name = "last_webhook_at")
    private Instant lastWebhookAt;

    @Column(name = "is_sandbox", nullable = false)
    private boolean sandbox = true;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public Shipment(
            Long orderId,
            String carrier,
            String trackingCode,
            ShipmentStatus status,
            BigDecimal shippingFeeActual,
            BigDecimal codAmount
    ) {
        this.orderId = orderId;
        this.carrier = carrier;
        this.trackingCode = trackingCode;
        this.status = status != null ? status : ShipmentStatus.CREATED;
        this.shippingFeeActual = shippingFeeActual != null ? shippingFeeActual : BigDecimal.ZERO;
        this.codAmount = codAmount != null ? codAmount : BigDecimal.ZERO;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Shipment other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
