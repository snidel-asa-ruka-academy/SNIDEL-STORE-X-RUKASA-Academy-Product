package com.snidel.store.catalog.repository;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    List<ProductVariant> findByProductIdAndStatusOrderByIdAsc(Long productId, CatalogStatus status);

    List<ProductVariant> findByProductIdAndSizeAndStatus(Long productId, String size, CatalogStatus status);

    List<ProductVariant> findByProductIdOrderByIdAsc(Long productId);

    List<ProductVariant> findByIdIn(Collection<Long> ids);

    @Query(value = "SELECT * FROM product_variants WHERE id IN (:ids) ORDER BY id ASC FOR UPDATE", nativeQuery = true)
    List<ProductVariant> findAllByIdInOrderByIdAscForUpdate(@Param("ids") Collection<Long> ids);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    boolean existsByProductIdAndColorNameAndSize(Long productId, String colorName, String size);

    boolean existsByProductIdAndColorNameAndSizeAndIdNot(Long productId, String colorName, String size, Long id);

    @Query("""
            SELECT DISTINCT v.productId
            FROM ProductVariant v
            WHERE v.productId IN :productIds
              AND v.status = :status
              AND v.stock > 0
            """)
    Set<Long> findInStockProductIds(
            @Param("productIds") Collection<Long> productIds,
            @Param("status") CatalogStatus status
    );

    @Query("""
            SELECT MIN(v.price)
            FROM ProductVariant v
            WHERE v.productId = :productId
              AND v.status = :status
            """)
    Optional<BigDecimal> findMinActivePrice(
            @Param("productId") Long productId,
            @Param("status") CatalogStatus status
    );

    @Modifying
    @Query("update ProductVariant v set v.stock = v.stock - :qty, v.version = v.version + 1 where v.id = :id and v.stock >= :qty")
    int decreaseStock(@Param("id") Long id, @Param("qty") int qty);

    @Modifying
    @Query("update ProductVariant v set v.stock = v.stock + :qty, v.version = v.version + 1 where v.id = :id")
    int increaseStock(@Param("id") Long id, @Param("qty") int qty);

    @Query("""
            SELECT v.productId, COALESCE(SUM(v.stock), 0)
            FROM ProductVariant v
            WHERE v.productId IN :productIds
              AND v.status = :status
            GROUP BY v.productId
            """)
    List<Object[]> sumStockByProductIds(
            @Param("productIds") Collection<Long> productIds,
            @Param("status") CatalogStatus status
    );
}
