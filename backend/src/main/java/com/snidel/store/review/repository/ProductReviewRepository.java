package com.snidel.store.review.repository;

import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.entity.ProductReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProductReviewRepository extends JpaRepository<ProductReview, Long> {

    List<ProductReview> findByProductIdAndStatusOrderByCreatedAtDescIdDesc(Long productId, ReviewStatus status);

    boolean existsByProductIdAndUserId(Long productId, Long userId);

    List<ProductReview> findAllByOrderByCreatedAtDescIdDesc();

    List<ProductReview> findByStatusOrderByCreatedAtDescIdDesc(ReviewStatus status);

    @Query("""
            SELECT r.productId, r.fitFeedback, COUNT(r)
            FROM ProductReview r
            WHERE r.status = :status
            GROUP BY r.productId, r.fitFeedback
            """)
    List<Object[]> countByProductIdAndFitFeedbackForStatus(@Param("status") ReviewStatus status);
}
