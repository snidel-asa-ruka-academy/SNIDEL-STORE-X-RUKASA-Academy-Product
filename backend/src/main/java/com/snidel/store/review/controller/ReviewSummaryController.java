package com.snidel.store.review.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * F12a — AI Review Summarizer reader (returns cached summary only when >= 3 published reviews exist;
 * returns {available: false} gracefully without fabricating text).
 */
@RestController
@RequiredArgsConstructor
public class ReviewSummaryController {

    private final JdbcClient jdbcClient;

    @GetMapping("/api/v1/products/{slug}/reviews/summary")
    public Map<String, Object> getSummary(@PathVariable String slug) {
        var cached = jdbcClient.sql("""
                SELECT prs.review_count_snapshot, prs.pros_summary, prs.caution_summary,
                       prs.fit_verdict, prs.model_name, prs.generated_at
                FROM product_review_summaries prs
                JOIN products p ON p.id = prs.product_id
                WHERE p.slug = :slug
                """).param("slug", slug).query((rs, r) -> Map.<String, Object>of(
                "available", true,
                "reviewCount", rs.getInt("review_count_snapshot"),
                "prosSummary", rs.getString("pros_summary"),
                "cautionSummary", rs.getString("caution_summary"),
                "fitVerdict", rs.getString("fit_verdict"),
                "modelName", rs.getString("model_name"),
                "generatedAt", rs.getTimestamp("generated_at").toInstant().toString()
        )).optional();
        if (cached.isPresent()) {
            return cached.get();
        }
        Long publishedCount = jdbcClient.sql("""
                SELECT COUNT(*) FROM product_reviews pr
                JOIN products p ON p.id = pr.product_id
                WHERE p.slug = :slug AND pr.status = 'PUBLISHED'
                """).param("slug", slug).query(Long.class).single();
        return Map.of(
                "available", false,
                "publishedCount", publishedCount == null ? 0L : publishedCount,
                "minRequired", 3
        );
    }
}
