package com.snidel.store.gift.repository;

import com.snidel.store.gift.entity.GiftOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GiftOrderRepository extends JpaRepository<GiftOrder, Long> {

    Optional<GiftOrder> findByGiftToken(String giftToken);

    boolean existsByGiftToken(String giftToken);

    List<GiftOrder> findBySenderUserIdOrderByCreatedAtDescIdDesc(Long senderUserId);

    List<GiftOrder> findTop100ByOrderByCreatedAtDescIdDesc();

    List<GiftOrder> findTop100ByStatusOrderByCreatedAtDescIdDesc(String status);
}
