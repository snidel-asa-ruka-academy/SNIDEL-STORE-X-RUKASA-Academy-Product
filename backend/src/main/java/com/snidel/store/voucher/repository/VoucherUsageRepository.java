package com.snidel.store.voucher.repository;

import com.snidel.store.voucher.entity.VoucherUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {

    boolean existsByVoucherIdAndOrderId(Long voucherId, Long orderId);

    @Query("""
            SELECT COUNT(u) FROM VoucherUsage u
            WHERE u.voucher.id = :voucherId AND u.userId = :userId
            """)
    long countByVoucherIdAndUserId(@Param("voucherId") Long voucherId, @Param("userId") Long userId);

    @Query("""
            SELECT COUNT(u) FROM VoucherUsage u
            WHERE u.voucher.id = :voucherId AND LOWER(TRIM(u.guestEmail)) = :guestEmail
            """)
    long countByVoucherIdAndGuestEmail(@Param("voucherId") Long voucherId, @Param("guestEmail") String guestEmail);
}
