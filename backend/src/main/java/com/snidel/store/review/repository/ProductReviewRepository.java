package com.snidel.store.review.repository;

import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.entity.ProductReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductReviewRepository extends JpaRepository<ProductReview, Long> {

    List<ProductReview> findByProductIdAndStatusOrderByCreatedAtDescIdDesc(Long productId, ReviewStatus status);

    boolean existsByProductIdAndUserId(Long productId, Long userId);

    List<ProductReview> findAllByOrderByCreatedAtDescIdDesc();

    List<ProductReview> findByStatusOrderByCreatedAtDescIdDesc(ReviewStatus status);
}
