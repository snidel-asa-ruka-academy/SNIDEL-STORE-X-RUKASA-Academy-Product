package com.snidel.store.voucher.repository;

import com.snidel.store.voucher.entity.Voucher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCode(String code);

    boolean existsByCode(String code);

    List<Voucher> findAllByOrderByCreatedAtDescIdDesc();

    List<Voucher> findByActiveTrueOrderByCreatedAtDescIdDesc();

    /**
     * Atomically consumes one usage of the voucher. Returns 1 when the voucher was active,
     * inside its validity window, under its usage limit (if any), and successfully incremented;
     * returns 0 otherwise (not found, inactive, expired/not started, or exhausted).
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Voucher v
               set v.usedCount = v.usedCount + 1
             where v.code = :code
               and v.active = true
               and (v.usageLimit is null or v.usedCount < v.usageLimit)
               and (v.startsAt is null or v.startsAt <= :now)
               and (v.expiresAt is null or v.expiresAt > :now)
            """)
    int incrementUsedCountIfAvailable(@Param("code") String code, @Param("now") Instant now);
}
