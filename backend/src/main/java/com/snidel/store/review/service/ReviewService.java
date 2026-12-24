package com.snidel.store.review.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.review.api.ReviewApi;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.request.CreateReviewRequest;
import com.snidel.store.review.dto.response.AdminReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewsSummaryResponse;
import com.snidel.store.review.dto.response.ReviewEligibilityResponse;
import com.snidel.store.review.entity.ProductReview;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReviewService implements ReviewApi {

    private final ProductReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final OrderItemRepository orderItemRepository;
    private final IdentityApi identityApi;

    // ---------------------------------------------------------------------
    // Public storefront operations
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ProductReviewsSummaryResponse getPublicReviews(String slug) {
        Product product = loadActiveProduct(slug);
        List<ProductReview> reviews = reviewRepository
                .findByProductIdAndStatusOrderByCreatedAtDescIdDesc(product.getId(), ReviewStatus.PUBLISHED);
        return buildSummary(reviews);
    }

    @Transactional(readOnly = true)
    public ReviewEligibilityResponse getEligibility(String slug, String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = loadActiveProduct(slug);
        boolean alreadyReviewed = reviewRepository.existsByProductIdAndUserId(product.getId(), user.id());
        List<OrderItem> purchases = orderItemRepository.findVerifiedPurchaseItems(user.id(), product.getId());
        String purchasedSize = firstPurchasedSize(purchases);

        if (alreadyReviewed) {
            return new ReviewEligibilityResponse(
                    false, true, purchasedSize, "Bạn đã đánh giá sản phẩm này rồi.");
        }
        if (purchases.isEmpty()) {
            return new ReviewEligibilityResponse(
                    false, false, null, "Bạn cần mua sản phẩm này trước khi đánh giá.");
        }
        return new ReviewEligibilityResponse(true, false, purchasedSize, null);
    }

    @Transactional
    public ProductReviewResponse createReview(String slug, String firebaseUid, CreateReviewRequest request) {
        if (request == null
                || request.rating() == null
                || request.rating() < 1
                || request.rating() > 5
                || request.fitFeedback() == null
                || request.comment() == null
                || request.comment().isBlank()) {
            throw new BadRequestException("INVALID_REVIEW", "Dữ liệu đánh giá không hợp lệ.", "rating");
        }

        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = loadActiveProduct(slug);
        if (reviewRepository.existsByProductIdAndUserId(product.getId(), user.id())) {
            throw new ConflictException(
                    "REVIEW_ALREADY_EXISTS", "Bạn đã đánh giá sản phẩm này rồi.", "rating");
        }

        List<OrderItem> purchases = orderItemRepository.findVerifiedPurchaseItems(user.id(), product.getId());
        if (purchases.isEmpty()) {
            throw new ForbiddenException(
                    "REVIEW_NOT_PURCHASED", "Bạn cần mua sản phẩm này trước khi đánh giá.");
        }
        OrderItem purchase = purchases.get(0);

        String reviewerName = user.fullName() != null && !user.fullName().isBlank()
                ? user.fullName().trim()
                : "Khách hàng";
        ProductReview review = ProductReview.builder()
                .productId(product.getId())
                .userId(user.id())
                .orderId(purchase.getOrderId())
                .reviewerName(reviewerName)
                .rating(request.rating())
                .fitFeedback(request.fitFeedback())
                .purchasedSize(purchase.getSizeSnapshot())
                .heightCm(request.heightCm())
                .weightKg(request.weightKg())
                .comment(request.comment().trim())
                .status(ReviewStatus.PUBLISHED)
                .build();
        return toPublicResponse(reviewRepository.save(review));
    }

    // ---------------------------------------------------------------------
    // Admin operations
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AdminReviewResponse> listAdminReviews(ReviewStatus statusFilter) {
        List<ProductReview> reviews = statusFilter == null
                ? reviewRepository.findAllByOrderByCreatedAtDescIdDesc()
                : reviewRepository.findByStatusOrderByCreatedAtDescIdDesc(statusFilter);
        Map<Long, Product> productsById = loadProductsById(reviews);
        return reviews.stream()
                .map(review -> toAdminResponse(review, productsById.get(review.getProductId())))
                .toList();
    }

    @Transactional
    public AdminReviewResponse updateReviewStatus(Long id, ReviewStatus status) {
        if (status == null) {
            throw new BadRequestException("INVALID_REVIEW_STATUS", "Trạng thái đánh giá không được để trống.", "status");
        }
        ProductReview review = reviewRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
        review.setStatus(status);
        ProductReview saved = reviewRepository.save(review);
        Product product = productRepository.findById(saved.getProductId()).orElse(null);
        return toAdminResponse(saved, product);
    }

    // ---------------------------------------------------------------------
    // ReviewApi — AI Stylist grounding
    // ---------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Map<String, String> buildSummaryTexts(Collection<String> slugs) {
        if (slugs == null || slugs.isEmpty()) {
            return Map.of();
        }
        Map<String, String> summaries = new LinkedHashMap<>();
        for (String slug : slugs) {
            if (slug == null || slug.isBlank()) {
                continue;
            }
            String normalizedSlug = slug.trim();
            Product product = productRepository
                    .findBySlugAndStatusAndDeletedAtIsNull(normalizedSlug, CatalogStatus.ACTIVE)
                    .orElse(null);
            if (product == null) {
                continue;
            }
            List<ProductReview> reviews = reviewRepository
                    .findByProductIdAndStatusOrderByCreatedAtDescIdDesc(product.getId(), ReviewStatus.PUBLISHED);
            if (reviews.isEmpty()) {
                continue;
            }
            summaries.put(normalizedSlug, summarizeForStylist(reviews));
        }
        return summaries;
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private Product loadActiveProduct(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm.");
        }
        return productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(slug.trim(), CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
    }

    private static String firstPurchasedSize(List<OrderItem> purchases) {
        for (OrderItem item : purchases) {
            if (item.getSizeSnapshot() != null && !item.getSizeSnapshot().isBlank()) {
                return item.getSizeSnapshot();
            }
        }
        return null;
    }

    private Map<Long, Product> loadProductsById(List<ProductReview> reviews) {
        if (reviews.isEmpty()) {
            return Map.of();
        }
        List<Long> productIds = reviews.stream()
                .map(ProductReview::getProductId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
    }

    private static ProductReviewsSummaryResponse buildSummary(List<ProductReview> reviews) {
        long total = reviews.size();
        long[] ratingBuckets = new long[5];
        long ratingSum = 0;
        long runsSmall = 0;
        long trueToSize = 0;
        long runsLarge = 0;

        for (ProductReview review : reviews) {
            int rating = review.getRating() != null ? review.getRating().intValue() : 0;
            if (rating >= 1 && rating <= 5) {
                ratingBuckets[rating - 1]++;
            }
            ratingSum += rating;
            FitFeedback fit = review.getFitFeedback();
            if (fit == FitFeedback.RUNS_SMALL) {
                runsSmall++;
            } else if (fit == FitFeedback.TRUE_TO_SIZE) {
                trueToSize++;
            } else if (fit == FitFeedback.RUNS_LARGE) {
                runsLarge++;
            }
        }

        BigDecimal averageRating = total == 0
                ? BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(ratingSum).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);

        Map<String, Long> ratingCounts = new LinkedHashMap<>();
        for (int star = 1; star <= 5; star++) {
            ratingCounts.put(String.valueOf(star), ratingBuckets[star - 1]);
        }

        Map<FitFeedback, Long> fitCounts = new LinkedHashMap<>();
        fitCounts.put(FitFeedback.RUNS_SMALL, runsSmall);
        fitCounts.put(FitFeedback.TRUE_TO_SIZE, trueToSize);
        fitCounts.put(FitFeedback.RUNS_LARGE, runsLarge);

        List<ProductReviewResponse> items = reviews.stream()
                .map(ReviewService::toPublicResponse)
                .toList();
        return new ProductReviewsSummaryResponse(averageRating, total, ratingCounts, fitCounts, items);
    }

    private static String summarizeForStylist(List<ProductReview> reviews) {
        int total = reviews.size();
        int ratingSum = 0;
        long runsSmall = 0;
        long trueToSize = 0;
        long runsLarge = 0;
        for (ProductReview review : reviews) {
            ratingSum += review.getRating() != null ? review.getRating().intValue() : 0;
            FitFeedback fit = review.getFitFeedback();
            if (fit == FitFeedback.RUNS_SMALL) {
                runsSmall++;
            } else if (fit == FitFeedback.TRUE_TO_SIZE) {
                trueToSize++;
            } else if (fit == FitFeedback.RUNS_LARGE) {
                runsLarge++;
            }
        }
        BigDecimal average = BigDecimal.valueOf(ratingSum)
                .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
        StringBuilder builder = new StringBuilder();
        builder.append("Đánh giá thật: ")
                .append(total)
                .append(" lượt, ")
                .append(average.toPlainString())
                .append("/5 sao");
        if (trueToSize > 0) {
            builder.append(", ").append(trueToSize).append("/").append(total).append(" chuẩn size");
        }
        if (runsSmall > 0) {
            builder.append(", ").append(runsSmall).append("/").append(total).append(" chạy nhỏ");
        }
        if (runsLarge > 0) {
            builder.append(", ").append(runsLarge).append("/").append(total).append(" hơi rộng");
        }
        builder.append('.');
        return builder.toString();
    }

    private static ProductReviewResponse toPublicResponse(ProductReview review) {
        return new ProductReviewResponse(
                review.getId(),
                review.getReviewerName(),
                review.getRating() != null ? review.getRating().intValue() : 0,
                review.getFitFeedback(),
                review.getPurchasedSize(),
                review.getHeightCm() != null ? review.getHeightCm().intValue() : null,
                review.getWeightKg() != null ? review.getWeightKg().intValue() : null,
                review.getComment(),
                review.getOrderId() != null,
                review.getCreatedAt()
        );
    }

    private static AdminReviewResponse toAdminResponse(ProductReview review, Product product) {
        return new AdminReviewResponse(
                review.getId(),
                review.getProductId(),
                product != null ? product.getName() : null,
                product != null ? product.getSlug() : null,
                review.getReviewerName(),
                review.getRating() != null ? review.getRating().intValue() : 0,
                review.getFitFeedback(),
                review.getPurchasedSize(),
                review.getHeightCm() != null ? review.getHeightCm().intValue() : null,
                review.getWeightKg() != null ? review.getWeightKg().intValue() : null,
                review.getComment(),
                review.getStatus(),
                review.getOrderId() != null,
                review.getCreatedAt()
        );
    }
}
