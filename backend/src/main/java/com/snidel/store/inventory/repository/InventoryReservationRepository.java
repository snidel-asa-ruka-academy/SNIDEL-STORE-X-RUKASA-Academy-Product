package com.snidel.store.inventory.repository;

import com.snidel.store.inventory.entity.InventoryReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, Long> {

    List<InventoryReservation> findByReservationToken(String reservationToken);

    List<InventoryReservation> findByReservationTokenAndStatus(String reservationToken, String status);

    Optional<InventoryReservation> findFirstByReservationTokenOrderByIdAsc(String reservationToken);

    @Query(value = """
            SELECT COALESCE(SUM(quantity), 0)
            FROM inventory_reservations
            WHERE variant_id = :variantId
              AND status = 'ACTIVE'
              AND expires_at > :now
              AND (:excludeToken IS NULL OR reservation_token <> :excludeToken)
            """, nativeQuery = true)
    long sumActiveReservedByOthers(
            @Param("variantId") Long variantId,
            @Param("now") Instant now,
            @Param("excludeToken") String excludeToken
    );

    @Modifying
    @Query(value = """
            UPDATE inventory_reservations
            SET status = 'EXPIRED', updated_at = :now
            WHERE status = 'ACTIVE'
              AND expires_at < :now
            """, nativeQuery = true)
    int expireOverdue(@Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE InventoryReservation r
            SET r.status = 'CONSUMED', r.orderId = :orderId, r.updatedAt = :now
            WHERE r.reservationToken = :token
              AND r.status = 'ACTIVE'
            """)
    int consumeByReservationToken(
            @Param("token") String token,
            @Param("orderId") Long orderId,
            @Param("now") Instant now
    );

    @Modifying
    @Query("""
            UPDATE InventoryReservation r
            SET r.status = 'RELEASED', r.updatedAt = :now
            WHERE r.reservationToken = :token
              AND r.status = 'ACTIVE'
            """)
    int releaseByReservationToken(
            @Param("token") String token,
            @Param("now") Instant now
    );

    @Modifying
    @Query("""
            UPDATE InventoryReservation r
            SET r.status = 'RELEASED', r.updatedAt = :now
            WHERE r.sessionKey = :sessionKey
              AND r.status = 'ACTIVE'
            """)
    int releaseBySessionKey(
            @Param("sessionKey") String sessionKey,
            @Param("now") Instant now
    );
}
