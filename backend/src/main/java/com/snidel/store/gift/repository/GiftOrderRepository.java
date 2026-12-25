package com.snidel.store.gift.repository;

import com.snidel.store.gift.entity.GiftOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GiftOrderRepository extends JpaRepository<GiftOrder, Long> {

    Optional<GiftOrder> findByGiftToken(String giftToken);

    @Query(value = "SELECT * FROM gift_orders WHERE gift_token = :token FOR UPDATE", nativeQuery = true)
    Optional<GiftOrder> findByGiftTokenForUpdate(@Param("token") String token);

    @Query(value = "SELECT * FROM gift_orders WHERE order_id = :orderId FOR UPDATE", nativeQuery = true)
    Optional<GiftOrder> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    boolean existsByGiftToken(String giftToken);

    List<GiftOrder> findBySenderUserIdOrderByCreatedAtDescIdDesc(Long senderUserId);

    List<GiftOrder> findTop100ByOrderByCreatedAtDescIdDesc();

    List<GiftOrder> findTop100ByStatusOrderByCreatedAtDescIdDesc(String status);

    List<GiftOrder> findByStatusAndPaymentStatusAndScheduledSendAtLessThanEqualAndSentAtIsNull(
            String status,
            String paymentStatus,
            Instant now
    );

    List<GiftOrder> findByStatusAndExpiresAtBefore(String status, Instant now);
}
