package com.snidel.store.review.service;

import com.snidel.store.voice.client.GeminiLlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * F12a — Async Gemini Review Summarizer.
 * Builds cached pros/caution/fit summaries for products with at least 3 PUBLISHED reviews.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReviewSummaryScheduler {

    private static final int MAX_REVIEW_LINES = 20;

    private final JdbcClient jdbcClient;
    private final GeminiLlmClient geminiLlmClient;
    private final Clock clock;

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void scheduledSummarize() {
        summarizeEligibleProducts(5);
    }

    public int summarizeEligibleProducts(int maxBatch) {
        if (!geminiLlmClient.isConfigured() || maxBatch <= 0) {
            return 0;
        }

        List<EligibleProduct> eligible = jdbcClient.sql("""
                SELECT p.id, p.name, COUNT(*) AS review_count
                FROM products p
                JOIN product_reviews pr ON pr.product_id = p.id AND pr.status = 'PUBLISHED'
                LEFT JOIN product_review_summaries prs ON prs.product_id = p.id
                GROUP BY p.id, p.name, prs.review_count_snapshot
                HAVING COUNT(*) >= 3
                   AND (prs.review_count_snapshot IS NULL OR prs.review_count_snapshot < COUNT(*))
                ORDER BY p.id ASC
                LIMIT :maxBatch
                """)
                .param("maxBatch", maxBatch)
                .query((rs, rowNum) -> new EligibleProduct(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getInt("review_count")
                ))
                .list();

        int summarized = 0;
        for (EligibleProduct product : eligible) {
            try {
                List<String> lines = jdbcClient.sql("""
                        SELECT rating, fit_feedback, purchased_size, comment
                        FROM product_reviews
                        WHERE product_id = :pid AND status = 'PUBLISHED'
                        ORDER BY created_at DESC, id DESC
                        LIMIT :maxLines
                        """)
                        .param("pid", product.id())
                        .param("maxLines", MAX_REVIEW_LINES)
                        .query((rs, rowNum) -> formatReviewLine(
                                rs.getInt("rating"),
                                rs.getString("fit_feedback"),
                                rs.getString("purchased_size"),
                                rs.getString("comment")
                        ))
                        .list();

                Optional<GeminiLlmClient.ReviewSummaryResult> summary =
                        geminiLlmClient.summarizeReviews(product.name(), lines);
                if (summary.isEmpty()) {
                    continue;
                }
                GeminiLlmClient.ReviewSummaryResult result = summary.get();
                jdbcClient.sql("""
                        INSERT INTO product_review_summaries
                            (product_id, review_count_snapshot, pros_summary, caution_summary,
                             fit_verdict, model_name, generated_at)
                        VALUES (:pid, :count, :pros, :caution, :fit, :model, :now)
                        ON DUPLICATE KEY UPDATE
                            review_count_snapshot = VALUES(review_count_snapshot),
                            pros_summary = VALUES(pros_summary),
                            caution_summary = VALUES(caution_summary),
                            fit_verdict = VALUES(fit_verdict),
                            model_name = VALUES(model_name),
                            generated_at = VALUES(generated_at)
                        """)
                        .param("pid", product.id())
                        .param("count", product.reviewCount())
                        .param("pros", result.prosSummary())
                        .param("caution", result.cautionSummary())
                        .param("fit", result.fitVerdict())
                        .param("model", result.modelName())
                        .param("now", Instant.now(clock))
                        .update();
                summarized++;
            } catch (RuntimeException ex) {
                log.warn("Không tóm tắt được đánh giá cho sản phẩm {}: {}", product.id(), ex.getMessage());
            }
        }
        return summarized;
    }

    private static String formatReviewLine(int rating, String fitFeedback, String purchasedSize, String comment) {
        StringBuilder line = new StringBuilder("Đánh giá ").append(rating).append("/5");
        if (fitFeedback != null && !fitFeedback.isBlank()) {
            line.append("; form: ").append(fitFeedback.trim());
        }
        if (purchasedSize != null && !purchasedSize.isBlank()) {
            line.append("; size: ").append(purchasedSize.trim());
        }
        if (comment != null && !comment.isBlank()) {
            line.append("; nhận xét: ").append(comment.trim());
        }
        return line.toString();
    }

    private record EligibleProduct(Long id, String name, int reviewCount) {
    }
}
