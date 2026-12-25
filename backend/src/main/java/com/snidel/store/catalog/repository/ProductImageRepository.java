package com.snidel.store.catalog.repository;

import com.snidel.store.catalog.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    Optional<ProductImage> findByIdAndProductId(Long id, Long productId);

    List<ProductImage> findByProductIdOrderByDisplayOrderAscIdAsc(Long productId);

    List<ProductImage> findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(Collection<Long> productIds);

    @Modifying
    @Query("update ProductImage i set i.isPrimary = false where i.productId = :productId and i.isPrimary = true")
    int clearPrimaryForProduct(@Param("productId") Long productId);
}
