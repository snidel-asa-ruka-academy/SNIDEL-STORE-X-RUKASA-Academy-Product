package com.snidel.store.catalog.entity;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "products")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "slug", nullable = false, unique = true, length = 220)
    private String slug;

    @Column(name = "edition_code", length = 16)
    private String editionCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "edit_label", length = 20)
    private EditLabel editLabel;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "styling_note", columnDefinition = "TEXT")
    private String stylingNote;

    @Column(name = "base_price", nullable = false, precision = 12, scale = 0)
    private BigDecimal basePrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CatalogStatus status = CatalogStatus.ACTIVE;

    @Column(name = "is_preorder", nullable = false)
    private boolean isPreorder = false;

    @Column(name = "preorder_release_at")
    private Instant preorderReleaseAt;

    @Column(name = "preorder_deposit_percent", columnDefinition = "TINYINT UNSIGNED")
    private Integer preorderDepositPercent;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Builder
    public Product(
            Long categoryId,
            String name,
            String slug,
            String editionCode,
            EditLabel editLabel,
            String description,
            String stylingNote,
            BigDecimal basePrice,
            CatalogStatus status,
            Boolean isPreorder,
            Instant preorderReleaseAt,
            Integer preorderDepositPercent
    ) {
        this.categoryId = categoryId;
        this.name = name;
        this.slug = slug;
        this.editionCode = editionCode;
        this.editLabel = editLabel;
        this.description = description;
        this.stylingNote = stylingNote;
        this.basePrice = basePrice;
        this.status = status != null ? status : CatalogStatus.ACTIVE;
        this.isPreorder = Boolean.TRUE.equals(isPreorder);
        this.preorderReleaseAt = preorderReleaseAt;
        this.preorderDepositPercent = preorderDepositPercent;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Product other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
