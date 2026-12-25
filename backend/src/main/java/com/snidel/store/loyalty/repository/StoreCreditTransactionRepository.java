package com.snidel.store.loyalty.repository;

import com.snidel.store.loyalty.entity.StoreCreditTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreCreditTransactionRepository extends JpaRepository<StoreCreditTransaction, Long> {

    boolean existsByUserIdAndTxTypeAndReferenceCode(Long userId, String txType, String referenceCode);

    Page<StoreCreditTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);
}
