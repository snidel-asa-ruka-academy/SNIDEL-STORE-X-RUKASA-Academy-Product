package com.snidel.store.order.repository;

import com.snidel.store.order.domain.ShipmentStatus;
import com.snidel.store.order.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    List<Shipment> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);

    Optional<Shipment> findByTrackingCode(String trackingCode);

    boolean existsByOrderIdAndStatus(Long orderId, ShipmentStatus status);
}
