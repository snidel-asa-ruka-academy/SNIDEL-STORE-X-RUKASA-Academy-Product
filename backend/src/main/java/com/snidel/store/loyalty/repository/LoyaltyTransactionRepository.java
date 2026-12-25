package com.snidel.store.loyalty.repository;

import com.snidel.store.loyalty.entity.LoyaltyTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoyaltyTransactionRepository extends JpaRepository<LoyaltyTransaction, Long> {

    boolean existsByUserIdAndTxTypeAndReferenceCode(Long userId, String txType, String referenceCode);

    Page<LoyaltyTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);
}
