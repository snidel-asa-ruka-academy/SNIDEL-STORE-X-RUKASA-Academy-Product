package com.snidel.store.aftersales.entity;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.domain.ReturnRequestType;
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

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "return_requests")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReturnRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_code", nullable = false, length = 32)
    private String orderCode;

    @Column(name = "order_item_id")
    private Long orderItemId;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(name = "current_size", length = 20)
    private String currentSize;

    @Enumerated(EnumType.STRING)
    @Column(name = "requested_type", nullable = false, length = 20)
    private ReturnRequestType requestedType;

    @Column(name = "requested_size", length = 20)
    private String requestedSize;

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReturnRequestStatus status = ReturnRequestStatus.PENDING;

    @Column(name = "admin_note", length = 500)
    private String adminNote;

    @Column(name = "evidence_image_url", length = 500)
    private String evidenceImageUrl;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public ReturnRequest(
            Long orderId,
            String orderCode,
            Long orderItemId,
            String productName,
            String currentSize,
            ReturnRequestType requestedType,
            String requestedSize,
            String reason,
            String contactEmail,
            String contactPhone,
            ReturnRequestStatus status,
            String adminNote,
            String evidenceImageUrl
    ) {
        this.orderId = orderId;
        this.orderCode = orderCode;
        this.orderItemId = orderItemId;
        this.productName = productName;
        this.currentSize = currentSize;
        this.requestedType = requestedType;
        this.requestedSize = requestedSize;
        this.reason = reason;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.status = status != null ? status : ReturnRequestStatus.PENDING;
        this.adminNote = adminNote;
        this.evidenceImageUrl = evidenceImageUrl;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReturnRequest other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
