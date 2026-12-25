package com.snidel.store.carrier.entity;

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

@Entity
@Table(name = "shipment_webhook_logs")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShipmentWebhookLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "carrier", nullable = false, length = 40)
    private String carrier;

    @Column(name = "tracking_code", length = 64)
    private String trackingCode;

    @Column(name = "event_status", nullable = false, length = 40)
    private String eventStatus;

    @Column(name = "payload_json", columnDefinition = "JSON")
    private String payloadJson;

    @Column(name = "signature_valid", nullable = false)
    private boolean signatureValid;

    @Column(name = "processed", nullable = false)
    private boolean processed;

    @Column(name = "error_message", length = 300)
    private String errorMessage;

    @CreatedDate
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Builder
    public ShipmentWebhookLog(
            String carrier,
            String trackingCode,
            String eventStatus,
            String payloadJson,
            boolean signatureValid,
            boolean processed,
            String errorMessage
    ) {
        this.carrier = carrier;
        this.trackingCode = trackingCode;
        this.eventStatus = eventStatus;
        this.payloadJson = payloadJson;
        this.signatureValid = signatureValid;
        this.processed = processed;
        this.errorMessage = errorMessage;
    }
}
