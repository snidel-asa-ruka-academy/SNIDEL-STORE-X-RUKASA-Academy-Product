package com.snidel.store.voucher.repository;

import com.snidel.store.voucher.entity.VoucherUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {

    boolean existsByVoucherIdAndOrderId(Long voucherId, Long orderId);

    Optional<VoucherUsage> findByVoucherIdAndOrderId(Long voucherId, Long orderId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update VoucherUsage u
               set u.releasedAt = :now
             where u.id = :id and u.releasedAt is null
            """)
    int markReleasedIfActive(@Param("id") Long id, @Param("now") Instant now);

    @Query("""
            SELECT COUNT(u) FROM VoucherUsage u
            WHERE u.voucher.id = :voucherId AND u.userId = :userId AND u.releasedAt IS NULL
            """)
    long countByVoucherIdAndUserId(@Param("voucherId") Long voucherId, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(u) FROM VoucherUsage u
            WHERE u.voucher.id = :voucherId AND LOWER(TRIM(u.guestEmail)) = :guestEmail AND u.releasedAt IS NULL
            """)
    long countByVoucherIdAndGuestEmail(@Param("voucherId") Long voucherId, @Param("guestEmail") String guestEmail);
}
