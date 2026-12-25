package com.snidel.store.restock.repository;

import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.entity.RestockSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RestockSubscriptionRepository extends JpaRepository<RestockSubscription, Long> {

    Optional<RestockSubscription> findByVariantIdAndEmail(Long variantId, String email);

    List<RestockSubscription> findAllByOrderByCreatedAtDescIdDesc();

    List<RestockSubscription> findByStatusOrderByCreatedAtDescIdDesc(RestockStatus status);

    List<RestockSubscription> findByVariantIdAndStatus(Long variantId, RestockStatus status);

    long countByProductIdAndStatus(Long productId, RestockStatus status);

    @Query("""
            SELECT r.variantId, COUNT(r)
            FROM RestockSubscription r
            WHERE r.status = :status
            GROUP BY r.variantId
            ORDER BY COUNT(r) DESC, r.variantId ASC
            """)
    List<Object[]> countByVariantIdForStatus(@Param("status") RestockStatus status);

    @Query("""
            SELECT r.productId, COUNT(r)
            FROM RestockSubscription r
            WHERE r.status = :status
            GROUP BY r.productId
            """)
    List<Object[]> countByProductIdForStatus(@Param("status") RestockStatus status);
}
