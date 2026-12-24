package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.FitAlertResponse;
import com.snidel.store.admin.dto.response.MerchandisingInsightsResponse;
import com.snidel.store.admin.dto.response.RestockPriorityResponse;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MerchandisingInsightsService {

    private static final int MAX_RESTOCK_PRIORITY = 10;

    private final ProductReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final RestockSubscriptionRepository restockSubscriptionRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductVariantRepository productVariantRepository;

    @Transactional(readOnly = true)
    public MerchandisingInsightsResponse getInsights() {
        return new MerchandisingInsightsResponse(buildFitAlerts(), buildRestockPriority());
    }

    private List<FitAlertResponse> buildFitAlerts() {
        List<Object[]> rows = reviewRepository.countByProductIdAndFitFeedbackForStatus(ReviewStatus.PUBLISHED);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<Long, FitCounts> countsByProduct = new LinkedHashMap<>();
        for (Object[] row : rows) {
            if (row == null || row.length < 3 || row[0] == null) {
                continue;
            }
            Long productId = ((Number) row[0]).longValue();
            FitFeedback fit = row[1] instanceof FitFeedback feedback ? feedback : null;
            long count = row[2] instanceof Number number ? number.longValue() : 0L;
            FitCounts counts = countsByProduct.computeIfAbsent(productId, ignored -> new FitCounts());
            counts.total += count;
            if (fit == FitFeedback.RUNS_SMALL) {
                counts.runsSmall += count;
            } else if (fit == FitFeedback.TRUE_TO_SIZE) {
                counts.trueToSize += count;
            } else if (fit == FitFeedback.RUNS_LARGE) {
                counts.runsLarge += count;
            }
        }
        Map<Long, Product> productsById = loadProductsById(countsByProduct.keySet());

        List<FitAlertResponse> alerts = new ArrayList<>();
        for (Map.Entry<Long, FitCounts> entry : countsByProduct.entrySet()) {
            FitCounts counts = entry.getValue();
            if (counts.total < 1) {
                continue;
            }
            Product product = productsById.get(entry.getKey());
            if (product == null) {
                continue;
            }
            String skewType = resolveSkewType(counts.runsSmall, counts.runsLarge);
            long maxSkew = Math.max(counts.runsSmall, counts.runsLarge);
            int skewPct = (int) Math.round(maxSkew * 100.0 / counts.total);
            boolean isStrongAlert = counts.total >= 2 && skewPct >= 50;
            alerts.add(new FitAlertResponse(
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    (int) counts.total,
                    (int) counts.runsSmall,
                    (int) counts.trueToSize,
                    (int) counts.runsLarge,
                    skewType,
                    skewPct,
                    isStrongAlert,
                    buildRecommendation(counts.total, skewType, skewPct)
            ));
        }
        alerts.sort(Comparator
                .comparingInt(FitAlertResponse::skewPct).reversed()
                .thenComparing(Comparator.comparingInt(FitAlertResponse::totalReviews).reversed())
                .thenComparing(FitAlertResponse::productId, Comparator.nullsLast(Comparator.naturalOrder())));
        return alerts;
    }

    private List<RestockPriorityResponse> buildRestockPriority() {
        Map<Long, Long> waitingByProduct = toCountMap(
                restockSubscriptionRepository.countByProductIdForStatus(RestockStatus.WAITING));
        Map<Long, Long> wishlistByProduct = toCountMap(wishlistItemRepository.countByProductId());

        Set<Long> candidateIds = new LinkedHashSet<>();
        waitingByProduct.forEach((productId, count) -> {
            if (count != null && count > 0) {
                candidateIds.add(productId);
            }
        });
        wishlistByProduct.forEach((productId, count) -> {
            if (count != null && count > 0) {
                candidateIds.add(productId);
            }
        });
        if (candidateIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Long> stockByProduct = toCountMap(
                productVariantRepository.sumStockByProductIds(candidateIds, CatalogStatus.ACTIVE));
        Map<Long, Product> productsById = loadProductsById(candidateIds);

        List<RestockPriorityResponse> priorities = new ArrayList<>();
        for (Long productId : candidateIds) {
            Product product = productsById.get(productId);
            if (product == null) {
                continue;
            }
            long waiting = waitingByProduct.getOrDefault(productId, 0L);
            long wishlist = wishlistByProduct.getOrDefault(productId, 0L);
            long totalStock = stockByProduct.getOrDefault(productId, 0L);
            long demandScore = waiting * 2 + wishlist;
            priorities.add(new RestockPriorityResponse(
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    waiting,
                    wishlist,
                    totalStock,
                    demandScore
            ));
        }
        priorities.sort(Comparator
                .comparingLong(RestockPriorityResponse::demandScore).reversed()
                .thenComparing(Comparator.comparingLong(RestockPriorityResponse::waitingRestockCount).reversed())
                .thenComparing(Comparator.comparingLong(RestockPriorityResponse::wishlistCount).reversed())
                .thenComparing(RestockPriorityResponse::productId, Comparator.nullsLast(Comparator.naturalOrder())));
        if (priorities.size() > MAX_RESTOCK_PRIORITY) {
            return List.copyOf(priorities.subList(0, MAX_RESTOCK_PRIORITY));
        }
        return priorities;
    }

    private Map<Long, Product> loadProductsById(Set<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
    }

    private static Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> result = new HashMap<>();
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            Long productId = ((Number) row[0]).longValue();
            long count = row[1] instanceof Number number ? number.longValue() : 0L;
            result.put(productId, count);
        }
        return result;
    }

    private static String resolveSkewType(long runsSmall, long runsLarge) {
        if (runsSmall > runsLarge) {
            return "RUNS_SMALL";
        }
        if (runsLarge > runsSmall) {
            return "RUNS_LARGE";
        }
        return "BALANCED";
    }

    private static String buildRecommendation(long totalReviews, String skewType, int skewPct) {
        if (totalReviews < 2) {
            return "Chưa đủ đánh giá để kết luận lệch form, tiếp tục theo dõi.";
        }
        if (skewPct >= 50 && "RUNS_SMALL".equals(skewType)) {
            return "Nên bổ sung ghi chú form nhỏ, khách nên tăng 1 size.";
        }
        if (skewPct >= 50 && "RUNS_LARGE".equals(skewType)) {
            return "Nên bổ sung ghi chú form rộng, khách nên giảm 1 size.";
        }
        return "Form tương đối cân bằng, tiếp tục theo dõi phản hồi khách hàng.";
    }

    private static final class FitCounts {
        private long total;
        private long runsSmall;
        private long trueToSize;
        private long runsLarge;
    }
}
