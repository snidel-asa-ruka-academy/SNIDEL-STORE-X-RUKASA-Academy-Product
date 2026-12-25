package com.snidel.store.analytics.entity;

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
@Table(name = "product_events")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "order_code", length = 32)
    private String orderCode;

    @Column(name = "platform", nullable = false, length = 16)
    private String platform = "WEB";

    @Column(name = "metadata", columnDefinition = "JSON")
    private String metadata;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public ProductEvent(
            String sessionId,
            Long userId,
            String eventType,
            Long productId,
            String orderCode,
            String platform,
            String metadata
    ) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.eventType = eventType;
        this.productId = productId;
        this.orderCode = orderCode;
        this.platform = platform != null ? platform : "WEB";
        this.metadata = metadata;
    }
}
