package com.snidel.store.review.entity;

import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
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

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "product_reviews")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "reviewer_name", nullable = false, length = 120)
    private String reviewerName;

    @Column(name = "rating", nullable = false)
    private Byte rating;

    @Enumerated(EnumType.STRING)
    @Column(name = "fit_feedback", nullable = false, length = 20)
    private FitFeedback fitFeedback;

    @Column(name = "purchased_size", length = 20)
    private String purchasedSize;

    @Column(name = "height_cm")
    private Short heightCm;

    @Column(name = "weight_kg")
    private Short weightKg;

    @Column(name = "comment", nullable = false, length = 1000)
    private String comment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReviewStatus status = ReviewStatus.PUBLISHED;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public ProductReview(
            Long productId,
            Long userId,
            Long orderId,
            String reviewerName,
            Integer rating,
            FitFeedback fitFeedback,
            String purchasedSize,
            Integer heightCm,
            Integer weightKg,
            String comment,
            ReviewStatus status
    ) {
        this.productId = productId;
        this.userId = userId;
        this.orderId = orderId;
        this.reviewerName = reviewerName;
        this.rating = rating != null ? rating.byteValue() : null;
        this.fitFeedback = fitFeedback;
        this.purchasedSize = purchasedSize;
        this.heightCm = heightCm != null ? heightCm.shortValue() : null;
        this.weightKg = weightKg != null ? weightKg.shortValue() : null;
        this.comment = comment;
        this.status = status != null ? status : ReviewStatus.PUBLISHED;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ProductReview other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
