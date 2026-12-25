package com.snidel.store.loyalty.repository;

import com.snidel.store.loyalty.entity.LoyaltyAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LoyaltyAccountRepository extends JpaRepository<LoyaltyAccount, Long> {

    @Query(value = "SELECT * FROM loyalty_accounts WHERE user_id = :userId FOR UPDATE", nativeQuery = true)
    Optional<LoyaltyAccount> findByUserIdForUpdate(@Param("userId") Long userId);
}
