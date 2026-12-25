package com.snidel.store.analytics.repository;

import com.snidel.store.analytics.entity.ProductEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ProductEventRepository extends JpaRepository<ProductEvent, Long> {

    List<ProductEvent> findByCreatedAtGreaterThanEqual(Instant from);

    @Modifying
    @Query(value = "DELETE FROM product_events WHERE created_at < :cutoff LIMIT 5000", nativeQuery = true)
    int deleteOlderThanBatch(@Param("cutoff") Instant cutoff);
}
