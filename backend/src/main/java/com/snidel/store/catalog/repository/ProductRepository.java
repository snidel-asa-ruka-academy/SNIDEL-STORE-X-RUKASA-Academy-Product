package com.snidel.store.catalog.repository;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("""
            SELECT new com.snidel.store.catalog.repository.ProductListRow(
                p.id, p.name, p.slug, c.name, p.editionCode, p.editLabel, p.basePrice, p.status,
                p.isPreorder, p.preorderReleaseAt, p.preorderDepositPercent
            )
            FROM Product p
            JOIN Category c ON c.id = p.categoryId
            WHERE p.status = :activeStatus
              AND p.deletedAt IS NULL
              AND c.status = :activeStatus
              AND (:qPattern IS NULL OR LOWER(p.name) LIKE :qPattern)
              AND (:categorySlug IS NULL OR c.slug = :categorySlug)
              AND (:editionCode IS NULL OR p.editionCode = :editionCode)
              AND (:editLabel IS NULL OR p.editLabel = :editLabel)
              AND (:minPrice IS NULL OR p.basePrice >= :minPrice)
              AND (:maxPrice IS NULL OR p.basePrice <= :maxPrice)
              AND (:variantSize IS NULL OR EXISTS (
                  SELECT 1 FROM ProductVariant v
                  WHERE v.productId = p.id
                    AND v.status = :activeStatus
                    AND UPPER(v.size) = :variantSize
                    AND v.stock > 0
              ))
            """)
    Page<ProductListRow> findPublicProducts(
            @Param("activeStatus") CatalogStatus activeStatus,
            @Param("qPattern") String qPattern,
            @Param("categorySlug") String categorySlug,
            @Param("editionCode") String editionCode,
            @Param("editLabel") EditLabel editLabel,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("variantSize") String variantSize,
            Pageable pageable
    );

    @Query("""
            SELECT new com.snidel.store.catalog.repository.ProductListRow(
                p.id, p.name, p.slug, c.name, p.editionCode, p.editLabel, p.basePrice, p.status,
                p.isPreorder, p.preorderReleaseAt, p.preorderDepositPercent
            )
            FROM Product p
            JOIN Category c ON c.id = p.categoryId
            WHERE p.deletedAt IS NULL
            """)
    Page<ProductListRow> findAdminProducts(Pageable pageable);

    Optional<Product> findBySlugAndStatusAndDeletedAtIsNull(String slug, CatalogStatus status);

    List<Product> findBySlugInAndStatusAndDeletedAtIsNull(Collection<String> slugs, CatalogStatus status);

    List<Product> findByStatusAndDeletedAtIsNullOrderByIdAsc(CatalogStatus status);

    Optional<Product> findByIdAndDeletedAtIsNull(Long id);

    List<Product> findByIdIn(Collection<Long> ids);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);
}
