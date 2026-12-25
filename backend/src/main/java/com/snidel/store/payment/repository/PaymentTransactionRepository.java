package com.snidel.store.payment.repository;

import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.payment.domain.PaymentTransactionType;
import com.snidel.store.payment.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    List<PaymentTransaction> findByOrderIdOrderByCreatedAtDesc(Long orderId);

    long countByOrderIdAndType(Long orderId, PaymentTransactionType type);

    Optional<PaymentTransaction> findFirstByOrderIdAndTypeAndStatusOrderByCreatedAtDesc(
            Long orderId,
            PaymentTransactionType type,
            PaymentTransactionStatus status
    );

    Optional<PaymentTransaction> findByMerchantRequestId(String merchantRequestId);

    Optional<PaymentTransaction> findFirstByOrderIdAndStatusOrderByIdDesc(
            Long orderId,
            PaymentTransactionStatus status
    );

    boolean existsByProviderAndProviderTransactionId(PaymentMethod provider, String providerTransactionId);

    @Query("""
            SELECT COALESCE(SUM(pt.amount), 0)
            FROM PaymentTransaction pt
            WHERE pt.orderId = :orderId
              AND pt.type = com.snidel.store.payment.domain.PaymentTransactionType.PAYMENT
              AND pt.status = com.snidel.store.payment.domain.PaymentTransactionStatus.SUCCEEDED
            """)
    BigDecimal sumSucceededPaymentsByOrderId(@Param("orderId") Long orderId);

    @Query("""
            SELECT COALESCE(SUM(pt.amount), 0)
            FROM PaymentTransaction pt
            WHERE pt.orderId = :orderId
              AND pt.type = com.snidel.store.payment.domain.PaymentTransactionType.REFUND
              AND pt.status = com.snidel.store.payment.domain.PaymentTransactionStatus.SUCCEEDED
            """)
    BigDecimal sumSucceededRefundsByOrderId(@Param("orderId") Long orderId);

    @Modifying
    @Query("""
            UPDATE PaymentTransaction pt
            SET pt.status = :terminalStatus
            WHERE pt.orderId = :orderId
              AND pt.type = com.snidel.store.payment.domain.PaymentTransactionType.PAYMENT
              AND pt.status IN (
                  com.snidel.store.payment.domain.PaymentTransactionStatus.INITIATED,
                  com.snidel.store.payment.domain.PaymentTransactionStatus.PENDING
              )
            """)
    int expireOrCancelActivePayments(
            @Param("orderId") Long orderId,
            @Param("terminalStatus") PaymentTransactionStatus terminalStatus
    );
}
