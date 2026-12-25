package com.snidel.store.voucher.repository;

import com.snidel.store.voucher.entity.Voucher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCode(String code);

    boolean existsByCode(String code);

    List<Voucher> findAllByOrderByCreatedAtDescIdDesc();

    List<Voucher> findByActiveTrueOrderByCreatedAtDescIdDesc();

    /**
     * Atomically consumes one usage of the voucher (legacy signature, zero budget increment).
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

    /**
     * Atomically consumes one usage AND reserves the discount amount against the campaign budget.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Voucher v
               set v.usedCount = v.usedCount + 1,
                   v.usedBudget = v.usedBudget + :discountAmount
             where v.code = :code
               and v.active = true
               and (v.usageLimit is null or v.usedCount < v.usageLimit)
               and (v.maxBudget is null or v.usedBudget + :discountAmount <= v.maxBudget)
               and (v.startsAt is null or v.startsAt <= :now)
               and (v.expiresAt is null or v.expiresAt > :now)
            """)
    int consumeWithBudgetIfAvailable(
            @Param("code") String code,
            @Param("discountAmount") BigDecimal discountAmount,
            @Param("now") Instant now
    );

    /**
     * Atomically restores one usage and subtracts the original discount amount without going negative.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Voucher v
               set v.usedCount = case when v.usedCount > 0 then v.usedCount - 1 else 0 end,
                   v.usedBudget = case when v.usedBudget > :discountAmount then v.usedBudget - :discountAmount else 0 end
             where v.id = :id
            """)
    int releaseUsageAndBudget(@Param("id") Long id, @Param("discountAmount") BigDecimal discountAmount);
}
