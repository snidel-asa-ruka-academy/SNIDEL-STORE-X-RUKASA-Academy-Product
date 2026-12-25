package com.snidel.store.carrier.repository;

import com.snidel.store.carrier.entity.ShipmentWebhookLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentWebhookLogRepository extends JpaRepository<ShipmentWebhookLog, Long> {
    boolean existsByCarrierAndTrackingCodeAndEventStatusAndProcessedTrue(
            String carrier, String trackingCode, String eventStatus);
}
