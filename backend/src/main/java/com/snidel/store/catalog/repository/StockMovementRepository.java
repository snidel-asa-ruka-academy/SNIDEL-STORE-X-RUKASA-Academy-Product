package com.snidel.store.catalog.repository;

import com.snidel.store.catalog.entity.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findTop50ByVariantIdOrderByCreatedAtDescIdDesc(Long variantId);
}
