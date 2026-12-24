package com.snidel.store.restock.repository;

import com.snidel.store.restock.entity.RestockSubscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RestockSubscriptionRepository extends JpaRepository<RestockSubscription, Long> {

    Optional<RestockSubscription> findByVariantIdAndEmail(Long variantId, String email);
}
